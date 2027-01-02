#!/bin/sh
# Checks that a Maven application can use the published starter: copies samples/chat into a fresh project with
# spring-boot-starter-parent, so every version comes from Spring Boot or the starter's POM, then runs its tests.
#
# Usage: scripts/consumer-check.sh <version> [staging|central] [spring-boot-version]
#   staging  (default) resolves the starter from build/staging-deploy, the repository JReleaser uploads; build it
#            first with ./gradlew -Pversion=<version> publishMavenPublicationToStagingRepository
#   central  resolves the starter from Maven Central, after a release
# Needs Maven 3.9 and Java 21. Set MVN to use a Maven that is not on the PATH.
set -eu

[ $# -ge 1 ] || { echo "Usage: $0 <version> [staging|central] [spring-boot-version]" >&2; exit 2; }
root=$(cd "$(dirname "$0")/.." && pwd)
version=$1
source=${2:-staging}
boot=${3:-$(sed -n 's/^spring-boot = "\(.*\)"$/\1/p' "$root/gradle/libs.versions.toml")}
staging="$root/build/staging-deploy"

case "$source" in
    staging)
        [ -f "$staging/com/goodspb/piji-spring-boot-starter/$version/piji-spring-boot-starter-$version.pom" ] ||
            { echo "No starter $version in $staging; publish to the staging repository first" >&2; exit 1; }
        repositories="<repositories><repository><id>staging</id><url>file://$staging</url></repository></repositories>"
        ;;
    central)
        repositories=""
        ;;
    *)
        echo "Unknown source '$source': use staging or central" >&2
        exit 2
        ;;
esac

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
cp -R "$root/samples/chat/src" "$work/src"

cat >"$work/pom.xml" <<EOF
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>$boot</version>
    <relativePath/>
  </parent>
  <groupId>com.example</groupId>
  <artifactId>consumer-check</artifactId>
  <version>1</version>
  <properties>
    <java.version>21</java.version>
  </properties>
  $repositories
  <dependencies>
    <dependency>
      <groupId>com.goodspb</groupId>
      <artifactId>piji-spring-boot-starter</artifactId>
      <version>$version</version>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-webmvc</artifactId>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-jdbc</artifactId>
    </dependency>
    <dependency>
      <groupId>com.h2database</groupId>
      <artifactId>h2</artifactId>
      <scope>runtime</scope>
    </dependency>
    <dependency>
      <groupId>org.springframework.boot</groupId>
      <artifactId>spring-boot-starter-test</artifactId>
      <scope>test</scope>
    </dependency>
  </dependencies>
</project>
EOF

# New downloads go to a throwaway repository, so a staged version never ends up in ~/.m2 in place of the
# released one.
"${MVN:-mvn}" -B -q -f "$work/pom.xml" "-Dmaven.repo.local=$work/m2" \
    "-Dmaven.repo.local.tail=$HOME/.m2/repository" test >"$work/maven.log" 2>&1 ||
    { cat "$work/maven.log" >&2; exit 1; }
# A build that ran no tests would pass too, so count them.
tests=$(cat "$work"/target/surefire-reports/*.xml 2>/dev/null |
    sed -n 's/.*<testsuite [^>]*tests="\([0-9]*\)".*/\1/p' | awk '{ sum += $1 } END { print sum + 0 }')
[ "$tests" -gt 0 ] || { echo "No tests ran in the consumer project" >&2; exit 1; }
echo "consumer check passed: $tests tests with starter $version from $source on Spring Boot $boot"
