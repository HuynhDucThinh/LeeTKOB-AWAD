# Stage 1: Build React 18 + Vite production bundle
FROM node:22-alpine AS builder

WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY index.html vite.config.ts tsconfig*.json ./
COPY src/ ./src/

# Dùng đường dẫn tương đối (/v1 và /api/auth) — Same-Origin 100% qua Caddy Gateway
ARG GIT_COMMIT=dev
ENV VITE_GIT_COMMIT=${GIT_COMMIT}
ENV VITE_API_BASE_URL=/v1
ENV VITE_AUTH_API_BASE_URL=/api/auth

RUN npm run build

# Stage 2: Serve static bundle bằng Nginx Alpine (~25MB)
FROM nginx:1.27-alpine AS runner

RUN rm -rf /usr/share/nginx/html/* /etc/nginx/conf.d/default.conf
COPY deploy/nginx/frontend.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/dist /usr/share/nginx/html

EXPOSE 80

HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
  CMD wget -qO- http://127.0.0.1:80/ || exit 1

CMD ["nginx", "-g", "daemon off;"]
