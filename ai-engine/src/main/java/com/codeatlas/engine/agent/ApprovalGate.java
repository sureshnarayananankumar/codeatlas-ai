package com.codeatlas.engine.agent;

import java.util.Map;

/** Blocks a side-effecting action until a human approves or rejects it (or it times out => rejected). */
public interface ApprovalGate {

    record Decision(boolean approved, String decidedBy, String comment) {
        public static Decision rejected(String why) {
            return new Decision(false, "system", why);
        }
    }

    Decision await(String runId, String agent, String action, Map<String, Object> details);

    /** Gate that rejects everything; used for read-only runs and the public demo. */
    static ApprovalGate denyAll() {
        return (runId, agent, action, details) -> Decision.rejected("Side-effecting actions are disabled for this run");
    }
}
