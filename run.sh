#!/bin/sh
# QuizSecureX — macOS / Linux launcher. Requires JDK 17+ and Maven.
cd "$(dirname "$0")"
mvn -q -DskipTests package || exit 1
exec java -jar target/quizsecurex.jar "$@"
