#!/usr/bin/env bash
# Build and run PayKaro locally: ./run.sh  then open http://localhost:8080
set -e
cd "$(dirname "$0")"
mvn spring-boot:run -q
