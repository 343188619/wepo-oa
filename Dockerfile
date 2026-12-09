FROM node:24-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
COPY server/package.json ./server/package.json
COPY web/package.json ./web/package.json
RUN npm ci --no-audit --no-fund
COPY . .
# releases / certs 属于运行时挂载目录，源码仓库不提交；构建阶段创建空目录保证 COPY 成功。
RUN mkdir -p releases certs && npm run build

FROM node:24-alpine
ENV NODE_ENV=production \
    PORT=8787 \
    HTTPS_PORT=8788 \
    HOST=0.0.0.0 \
    TZ=Asia/Shanghai \
    WEPO_DATA_DIR=/data \
    WEPO_UPLOAD_DIR=/data/uploads
WORKDIR /app
COPY --from=build /app/server ./server
COPY --from=build /app/web/dist ./web/dist
COPY --from=build /app/releases ./releases
COPY --from=build /app/certs ./certs
WORKDIR /app/server
RUN npm install --omit=dev --no-audit --no-fund
WORKDIR /app
RUN mkdir -p /data/uploads && chown -R node:node /data
USER node
EXPOSE 8787 8788
VOLUME ["/data"]
HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
  CMD wget -qO- http://127.0.0.1:8787/api/health || exit 1
CMD ["node", "server/index.js"]
