FROM maven:3.9.9-eclipse-temurin-17 AS listener-build
WORKDIR /listener
COPY backend/tiktok-live-listener/pom.xml .
RUN mvn -B -q dependency:go-offline
COPY backend/tiktok-live-listener/src ./src
RUN mvn -B -q package

FROM node:20-bookworm-slim
RUN apt-get update && apt-get install -y --no-install-recommends openjdk-17-jre-headless ca-certificates && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY backend/song-request/package.json ./package.json
RUN npm install --omit=dev
COPY backend/song-request/src ./src
COPY --from=listener-build /listener/target/tiktok-live-listener-1.0.0.jar ./tiktok-live-listener.jar
COPY backend/song-request/start.sh ./start.sh
RUN chmod +x ./start.sh
CMD ["/app/start.sh"]
