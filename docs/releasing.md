# Releasing

A release is driven by a tag. Pushing `v<version>` runs [`.github/workflows/release.yml`](../.github/workflows/release.yml),
which:

1. runs `check` and publishes the starter to `build/staging-deploy`, with the version from the tag;
2. runs [`scripts/consumer-check.sh`](../scripts/consumer-check.sh), which uses the staged starter from a Maven
   application;
3. runs JReleaser ([`jreleaser.yml`](../jreleaser.yml)), which signs the starter, uploads it to Maven Central and
   then creates the GitHub release.

A rejected upload stops the release before the GitHub release is created. A version on Maven Central can never be
changed or removed, so a failed release after the upload needs a new version.

Between releases, `gradle.properties` holds the next version with `-SNAPSHOT`. Release builds take their version
from the tag instead.

## Secrets

The starter shares piji's Maven Central namespace and signing key.
[piji's guide](https://github.com/goodspb/piji/blob/main/docs/releasing.md#one-time-setup) explains how to get
them. This repository needs its own copy of the secrets:

```sh
gh secret set JRELEASER_MAVENCENTRAL_USERNAME -R goodspb/piji-spring-boot-starter
gh secret set JRELEASER_MAVENCENTRAL_PASSWORD -R goodspb/piji-spring-boot-starter
gpg --armor --export <key-id> | gh secret set JRELEASER_GPG_PUBLIC_KEY -R goodspb/piji-spring-boot-starter
gpg --armor --export-secret-keys <key-id> | gh secret set JRELEASER_GPG_SECRET_KEY -R goodspb/piji-spring-boot-starter
gh secret set JRELEASER_GPG_PASSPHRASE -R goodspb/piji-spring-boot-starter
```

## Checking before a release

```sh
rm -rf build/staging-deploy
./gradlew -Pversion=0.1.0 check publishMavenPublicationToStagingRepository
scripts/consumer-check.sh 0.1.0 staging          # the Spring Boot version the build tests with
scripts/consumer-check.sh 0.1.0 staging 4.0.0    # the oldest supported one
```

## Releasing

```sh
git tag v0.1.0
git push origin v0.1.0
```

Then:

1. Watch the workflow. If it fails before the upload, fix the problem, delete the tag
   (`git push origin :v0.1.0`) and push it again.
2. When Maven Central has synced, usually within half an hour, check the published starter:
   `scripts/consumer-check.sh 0.1.0 central`.
3. Set `gradle.properties` to the next version, such as `0.2.0-SNAPSHOT`.
