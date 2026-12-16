FROM node:24.20.0-alpine AS frontend-builder
WORKDIR /build/frontend
COPY apps/react-app/package.json apps/react-app/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY apps/react-app/ ./
ENV VITE_API_BASE=/
RUN npm test && npm run lint && npm run build

FROM maven:3.9-eclipse-temurin-25 AS backend-builder
WORKDIR /build/backend
COPY apps/SE-form-backend/pom.xml ./
RUN mvn --batch-mode --no-transfer-progress dependency:go-offline
COPY apps/SE-form-backend/src ./src
COPY --from=frontend-builder /build/frontend/dist /build/frontend-dist
RUN mvn --batch-mode --no-transfer-progress -Pfrontend -Dfrontend.dist=/build/frontend-dist clean package

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=backend-builder /build/backend/target/SE_form_backend-0.0.1-SNAPSHOT.jar ./app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
CMD ["--spring.config.location=file:/config/application.yaml", "--server.address=0.0.0.0", "--server.port=8080"]
