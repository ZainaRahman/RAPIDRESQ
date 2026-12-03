#!/usr/bin/env bash
# Runs the Layer 1 integration tests against PostgreSQL.
# If TEST_DB_URL is not set, a throwaway PostgreSQL container (rapidresq-test-db, port 5434) is started with Docker.
set -euo pipefail

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$project_root"

if [ -z "${TEST_DB_URL:-}" ]; then
  if [ -z "$(docker ps -a --filter 'name=^rapidresq-test-db$' --format '{{.Names}}')" ]; then
    docker run -d --name rapidresq-test-db -p 5434:5432 \
      -e POSTGRES_DB=rapidresq_test -e POSTGRES_USER=rapidresq -e POSTGRES_PASSWORD=rapidresq \
      postgres:16-alpine > /dev/null
  else
    docker start rapidresq-test-db > /dev/null
  fi
  until docker exec rapidresq-test-db pg_isready -U rapidresq -d rapidresq_test > /dev/null 2>&1; do
    sleep 1
  done
  export TEST_DB_URL="jdbc:postgresql://localhost:5434/rapidresq_test"
fi

test_exit=0
./mvnw verify -Dgroups=Layer1 || test_exit=$?

if [ "$test_exit" -eq 0 ]; then
  echo "Layer 1 integration tests PASSED"
else
  echo "Layer 1 integration tests FAILED"
fi

exit "$test_exit"
