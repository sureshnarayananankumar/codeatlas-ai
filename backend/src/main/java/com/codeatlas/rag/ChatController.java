package com.codeatlas.rag;

import com.codeatlas.common.ApiException;
import com.codeatlas.common.Jsons;
import com.codeatlas.common.Maps;
import com.codeatlas.engine.rag.RetrievalStrategy;
import com.codeatlas.gateway.Caller;
import com.codeatlas.gateway.ModelGateway;
import com.codeatlas.gateway.provider.ChatCall;
import com.codeatlas.security.AuthUser;
import com.codeatlas.security.CurrentUser;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** AI conversational workspace: persistent conversations, streaming replies, optional grounding on documents. */
@Tag(name = "AI workspace")
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ConversationRepository conversations;
    private final ChatMessageRepository messages;
    private final ModelGateway gateway;
    private final RagService rag;

    public ChatController(ConversationRepository conversations, ChatMessageRepository messages, ModelGateway gateway, RagService rag) {
        this.conversations = conversations;
        this.messages = messages;
        this.gateway = gateway;
        this.rag = rag;
    }

    public record NewConversation(@Size(max = 200) String title, String provider, String model, Boolean useRag) {
    }

    public record SendMessage(@NotBlank @Size(max = 8000) String content, String provider, String model, Boolean useRag, String strategy) {
    }

    @GetMapping("/conversations")
    public List<Map<String, Object>> list() {
        AuthUser u = CurrentUser.get();
        return conversations.findByTenantIdAndUserIdOrderByUpdatedAtDesc(u.tenantId(), u.userId()).stream().map(ChatController::view).toList();
    }

    @PostMapping("/conversations")
    public Map<String, Object> create(@Valid @RequestBody NewConversation req) {
        AuthUser u = CurrentUser.get();
        Conversation c = conversations.save(Conversation.create().setTenantId(u.tenantId()).setUserId(u.userId())
                .setTitle(req.title() == null || req.title().isBlank() ? "New conversation" : req.title())
                .setProvider(req.provider()).setModel(req.model()).setUseRag(Boolean.TRUE.equals(req.useRag())));
        return view(c);
    }

    @DeleteMapping("/conversations/{id}")
    public Map<String, Object> delete(@PathVariable UUID id) {
        conversations.delete(owned(id));
        return Map.of("deleted", id.toString());
    }

    @GetMapping("/conversations/{id}/messages")
    public List<Map<String, Object>> history(@PathVariable UUID id) {
        owned(id);
        return messages.findByConversationIdOrderByCreatedAtAsc(id).stream().map(m -> Maps.of("id", m.getId(), "role", m.getRole(),
                "content", m.getContent(), "citations", Jsons.read(m.getCitations()), "provider", m.getProvider(), "model", m.getModel(),
                "inputTokens", m.getInputTokens(), "outputTokens", m.getOutputTokens(), "latencyMs", m.getLatencyMs(),
                "createdAt", m.getCreatedAt())).toList();
    }

    /** Streams the assistant reply as SSE: {@code meta} (citations), {@code delta}*, then {@code done} or {@code error}. */
    @PostMapping(value = "/conversations/{id}/messages", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter send(@PathVariable UUID id, @Valid @RequestBody SendMessage req) {
        Conversation conv = owned(id);
        Caller caller = Caller.current("chat");
        boolean useRag = req.useRag() != null ? req.useRag() : conv.isUseRag();
        List<ChatCall.Msg> history = messages.findByConversationIdOrderByCreatedAtAsc(id).stream()
                .map(m -> new ChatCall.Msg(m.getRole(), m.getContent())).toList();
        rag.screen(caller, req.content());
        messages.save(ChatMessage.create().setConversationId(id).setRole("user").setContent(req.content()));
        if (history.isEmpty()) conv.setTitle(req.content().length() > 60 ? req.content().substring(0, 57) + "..." : req.content());
        conversations.save(conv.setUpdatedAt(Instant.now()));

        SseEmitter emitter = new SseEmitter(180_000L);
        Thread.ofVirtual().name("chat-stream").start(() -> {
            StringBuilder streamed = new StringBuilder();
            try {
                Map<String, Object> usage;
                String answer;
                Object citations = null;
                if (useRag) {
                    RagService.Prepared p = rag.prepare(caller, req.content(), RetrievalStrategy.parse(req.strategy()), 6, "doc", history);
                    emitter.send(SseEmitter.event().name("meta").data(Map.of("retrieval", RetrievalService.view(p.retrieval()))));
                    Map<String, Object> r = rag.askStreaming(caller, p, d -> send(emitter, streamed, d));
                    answer = (String) r.get("answer");
                    citations = r.get("citations");
                    @SuppressWarnings("unchecked") Map<String, Object> u = (Map<String, Object>) r.get("usage");
                    usage = u;
                } else {
                    List<ChatCall.Msg> msgs = new java.util.ArrayList<>(history.subList(Math.max(0, history.size() - 10), history.size()));
                    msgs.add(new ChatCall.Msg("user", req.content()));
                    ModelGateway.Response resp = gateway.stream(caller, new ModelGateway.Request(firstNonBlank(req.provider(), conv.getProvider()),
                            firstNonBlank(req.model(), conv.getModel()), "You are CodeAtlas, a helpful senior software engineer. Be accurate and concise.",
                            msgs, 0.4, 1200, false, null, null), d -> send(emitter, streamed, d));
                    answer = resp.text();
                    usage = Maps.of("provider", resp.provider(), "model", resp.model(), "inputTokens", resp.inputTokens(),
                            "outputTokens", resp.outputTokens(), "costUsd", resp.costUsd(), "latencyMs", resp.latencyMs(), "fallbackFrom", resp.fallbackFrom());
                }
                ChatMessage saved = messages.save(ChatMessage.create().setConversationId(id).setRole("assistant").setContent(answer)
                        .setCitations(Jsons.write(citations)).setProvider(usage == null ? null : (String) usage.get("provider"))
                        .setModel(usage == null ? null : (String) usage.get("model"))
                        .setInputTokens(usage == null ? null : ((Number) usage.get("inputTokens")).longValue())
                        .setOutputTokens(usage == null ? null : ((Number) usage.get("outputTokens")).longValue())
                        .setLatencyMs(usage == null ? null : ((Number) usage.get("latencyMs")).longValue()));
                emitter.send(SseEmitter.event().name("done").data(Maps.of("messageId", saved.getId(), "answer", answer,
                        "citations", citations, "usage", usage)));
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.send(SseEmitter.event().name("error").data(Map.of("message", e instanceof ApiException ? e.getMessage() : "Reply failed")));
                    emitter.complete();
                } catch (IOException | IllegalStateException ex) {
                    emitter.completeWithError(e);
                }
            }
        });
        return emitter;
    }

    private static void send(SseEmitter emitter, StringBuilder sb, String delta) {
        sb.append(delta);
        try {
            emitter.send(SseEmitter.event().name("delta").data(Map.of("text", delta)));
        } catch (IOException e) {
            throw new IllegalStateException("client disconnected");
        }
    }

    private Conversation owned(UUID id) {
        AuthUser u = CurrentUser.get();
        return conversations.findByIdAndTenantIdAndUserId(id, u.tenantId(), u.userId()).orElseThrow(() -> ApiException.notFound("Conversation"));
    }

    static Map<String, Object> view(Conversation c) {
        return Maps.of("id", c.getId(), "title", c.getTitle(), "provider", c.getProvider(), "model", c.getModel(), "useRag", c.isUseRag(),
                "createdAt", c.getCreatedAt(), "updatedAt", c.getUpdatedAt());
    }

    static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }
}
