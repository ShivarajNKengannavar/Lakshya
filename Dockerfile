# Lakshya: the website and the backend in one image. Used by docker-compose.yml.
#   docker compose up -d        then open http://localhost:8080

# 1. Build the website
FROM node:24-alpine AS web
WORKDIR /web
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
# Google sign-in is optional; its client ID is public and baked into the website at build time.
# docker compose passes VITE_GOOGLE_CLIENT_ID; Render passes the service variable LAKSHYA_GOOGLE_CLIENT_ID as a build argument.
ARG LAKSHYA_GOOGLE_CLIENT_ID=
ARG VITE_GOOGLE_CLIENT_ID=${LAKSHYA_GOOGLE_CLIENT_ID}
ENV VITE_GOOGLE_CLIENT_ID=$VITE_GOOGLE_CLIENT_ID VITE_API_BASE_URL=
RUN npm run build

# 2. Build the backend
FROM maven:3.9-eclipse-temurin-21 AS api
WORKDIR /build
COPY backend/pom.xml .
COPY backend/.mvn/ .mvn/
COPY backend/mvnw .
RUN mvn -B -q -DskipTests dependency:go-offline
COPY backend/src/ src/
RUN mvn -B -q -DskipTests package

# 3. Run
FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --uid 10001 lakshya
COPY --from=api /build/target/*.jar /app/lakshya.jar
COPY --from=web /web/dist/ /app/web/
USER 10001
ENV LAKSHYA_FRONTEND_DIST=/app/web/ \
    LAKSHYA_BIND_ADDRESS=0.0.0.0 \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/lakshya.jar"]
