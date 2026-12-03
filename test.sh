#!/usr/bin/env bash
# Runs the Spring Boot test suite (starts its own server on a random port with a fake clock).
set -e
cd "$(dirname "$0")"
mvn test -q
