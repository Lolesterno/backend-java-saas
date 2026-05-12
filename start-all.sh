#!/bin/bash

export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home

mkdir -p logs

echo "Iniciando servicios..."

mvn spring-boot:run -pl auth-service -Dspring-boot.run.profiles=dev > logs/auth-service.log 2>&1 &
echo "auth-service PID: $!"

mvn spring-boot:run -pl tenant-service -Dspring-boot.run.profiles=dev > logs/tenant-service.log 2>&1 &
echo "tenant-service PID: $!"

mvn spring-boot:run -pl billing-service -Dspring-boot.run.profiles=dev > logs/billing-service.log 2>&1 &
echo "billing-service PID: $!"

mvn spring-boot:run -pl payment-service -Dspring-boot.run.profiles=dev > logs/payment-service.log 2>&1 &
echo "payment-service PID: $!"

mvn spring-boot:run -pl fleet-service -Dspring-boot.run.profiles=dev > logs/fleet-service.log 2>&1 &
echo "fleet-service PID: $!"

mvn spring-boot:run -pl gateway-service -Dspring-boot.run.profiles=dev > logs/gateway-service.log 2>&1 &
echo "gateway-service PID: $!"

echo "Todos los servicios iniciados. Logs en backend/logs/"
echo "Para ver logs: tail -f logs/auth-service.log"

wait