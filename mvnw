#!/bin/sh
# Maven wrapper script
# Downloads Maven if not already present, then delegates to it.

MAVEN_WRAPPER_JAR="$( cd "$( dirname "$0" )" && pwd )/.mvn/wrapper/maven-wrapper.jar"
MAVEN_WRAPPER_PROPERTIES="$( cd "$( dirname "$0" )" && pwd )/.mvn/wrapper/maven-wrapper.properties"

if [ -r "$MAVEN_WRAPPER_JAR" ]; then
    DOWNLOAD_URL=
else
    DOWNLOAD_URL=$(grep distributionUrl "$MAVEN_WRAPPER_PROPERTIES" | sed 's/distributionUrl=//' | sed 's/\r//')
fi

exec java -jar "$MAVEN_WRAPPER_JAR" "$@" 2>/dev/null || \
  (echo "Maven Wrapper not bootstrapped. Run: mvn -N io.takari:maven:wrapper" >&2 && exit 1)
