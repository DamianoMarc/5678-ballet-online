#!/bin/sh
set -e
cd "$(dirname "$0")"
[ -f target/ballet-booking.jar ] || mvn -q -DskipTests package
exec java -jar target/ballet-booking.jar
