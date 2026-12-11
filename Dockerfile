FROM node:24.20.0-alpine AS frontend-builder

WORKDIR /build/frontend

COPY apps/react-app/package.json apps/react-app/package-lock.json ./
RUN npm ci

COPY apps/react-app/ ./
RUN npm run build


FROM maven:3.9-eclipse-temurin-25 AS backend-builder

WORKDIR /build/backend

COPY apps/SE-form-backend/pom.xml ./
RUN mvn --batch-mode --no-transfer-progress dependency:go-offline

COPY apps/SE-form-backend/src ./src
COPY --from=frontend-builder /build/frontend/dist ./src/main/resources/static

RUN mvn --batch-mode --no-transfer-progress package


FROM eclipse-temurin:25-jre

WORKDIR /app

COPY --from=backend-builder /build/backend/target/SE_form_backend-0.0.1-SNAPSHOT.jar ./app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
