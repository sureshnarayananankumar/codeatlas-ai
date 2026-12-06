# Build context: repository root.
FROM node:22-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend ./
RUN npx ng build

# Unprivileged nginx: runs as uid 101 and listens on 8080, so the container never runs as root
FROM nginxinc/nginx-unprivileged:1.29-alpine
COPY docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build --chown=101:101 /app/dist/frontend/browser /usr/share/nginx/html
USER 101
EXPOSE 8080
# API_URL is written into config.json at start-up so one image serves any environment
CMD ["/bin/sh", "-c", "echo \"{\\\"apiUrl\\\":\\\"${API_URL:-http://localhost:8080}\\\"}\" > /usr/share/nginx/html/config.json && exec nginx -g 'daemon off;'"]
