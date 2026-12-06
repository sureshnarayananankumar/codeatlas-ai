# Build context: repository root.
FROM node:22-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend ./
RUN npx ng build

FROM nginx:1.29-alpine
COPY docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist/frontend/browser /usr/share/nginx/html
# API_URL is written into config.json at start-up so one image serves any environment
CMD ["/bin/sh", "-c", "echo \"{\\\"apiUrl\\\":\\\"${API_URL:-http://localhost:8080}\\\"}\" > /usr/share/nginx/html/config.json && exec nginx -g 'daemon off;'"]
