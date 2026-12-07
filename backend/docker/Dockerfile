# Relay image for Virtual Cinema.
# Build from the repository root: docker build -f backend/docker/Dockerfile .
FROM eclipse-temurin:17-jdk-alpine AS build
WORKDIR /src
COPY backend/relay/RelayServer.java .
RUN javac -d /out RelayServer.java

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /out .
# non-root
RUN adduser -D -H relay
USER relay
EXPOSE 47555
ENV PORT=47555
ENTRYPOINT ["sh", "-c", "exec java -cp /app RelayServer ${PORT}"]
