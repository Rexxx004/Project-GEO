# Build the pinned self-hosted TikTok LIVE signer.
FROM node:22-bookworm-slim AS signer-build
ARG SIGNER_COMMIT=271ce9a4f5c8d2eda7c2899dc38f58c4a40b7d7e
RUN apt-get update && apt-get install -y --no-install-recommends git ca-certificates \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /src
RUN git clone --filter=blob:none --no-checkout https://github.com/RemakeLive/tiktok-signer.git signer \
    && git -C signer sparse-checkout init --cone \
    && git -C signer sparse-checkout set packages/tiktok-live \
    && git -C signer fetch --depth 1 origin "${SIGNER_COMMIT}" \
    && git -C signer checkout --detach "${SIGNER_COMMIT}"
WORKDIR /src/signer/packages/tiktok-live
RUN npm install --no-audit --no-fund \
    && npm run build

# Runtime image contains only the compiled package, its runtime dependencies,
# and GEOZEN's listener source. Node 22 is required by ttl-live.
FROM node:22-bookworm-slim
WORKDIR /app
COPY --from=signer-build /src/signer/packages/tiktok-live /app/vendor/tiktok-signer/packages/tiktok-live
COPY backend/tiktok-live-listener-node/src /app/backend/tiktok-live-listener-node/src
ENV GEOZEN_LISTENER_CONTROL_PORT=8788
EXPOSE 8788
CMD ["node", "/app/backend/tiktok-live-listener-node/src/server.js"]
