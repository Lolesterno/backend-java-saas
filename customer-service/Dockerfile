FROM eclipse-temurin:21-jre-alpine
RUN apk add --no-cache curl
WORKDIR /app
COPY target/customer-service-0.1.0-SNAPSHOT.jar app.jar
EXPOSE 8006
ENTRYPOINT ["java", "-jar", "app.jar"]