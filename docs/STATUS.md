# Status

Phase: 0 — T-007 signing key done; T-090 audit open
Task: T-007 create and back up the signing key — done; next is T-090 audit by a second AI (report only)
Last green commit: df44153 (CI run 51527084177: rules, build, device 26/34/35 green)
Release APK: signed v2 with CN=Kouhi, O=Kouhinata, C=ID (cert SHA-256 5B:99:77:E1:AD:1E:D4:22:EA:27:2E:05:2B:72:83:DE:22:C6:CE:AD:2D:59:99:A2:73:43:EA:3B:CE:74:15:39), 18,336,228 bytes, sha256 413dd135b154612abd24b68d65c6fae66bb80bd16601bdb5639982cefca9e052; Release APK run 51527086271 green
Signing setup: keystore outside repo at ~/kouhi-keys/kouhi-release.jks, backed up by owner; GitHub secrets KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD set; app/build.gradle.kts reads KEYSTORE_FILE, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD; release.yml runs testDebugUnitTest and assembleRelease
Waiting on owner: T-090 audit by a second AI (docs/05-work/AUDIT.md)
