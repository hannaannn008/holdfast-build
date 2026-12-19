# Shared Android release signing

All three Android repositories must use the **same owner-controlled keystore file and alias** so Android signature-level IPC permissions can authenticate each other.

## Required GitHub Actions secrets

Add the exact same values to each repository (JARVIS, Hold Fast and Nexora):

- `ANDROID_KEYSTORE_BASE64`: Base64 encoding of the release keystore file.
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: release key alias.
- `ANDROID_KEY_PASSWORD`: private-key password.

Do not commit the keystore, passwords, or decoded key. Do not paste them into chat, issues, pull requests, or source files.

## Create the keystore securely

Create one keystore locally on a trusted device using Android Studio's key generation flow or `keytool`. Back it up in two secure locations. Record the alias and passwords in a password manager. Never regenerate a replacement casually: Android will reject updates signed with a different certificate.

Convert the keystore to Base64 locally, then add it as the repository secret `ANDROID_KEYSTORE_BASE64`. Add the other three values as Actions secrets in each repository's Settings → Secrets and variables → Actions. The same exact keystore and credentials must be used in all three repositories.

## Build and verify

Run each repository's **signed release APK** workflow manually. Each workflow verifies its APK signature and prints the signing-certificate SHA-256 digest. Compare the digest across all three workflow logs; it must match exactly.

Debug APKs are not release builds and must not be used to validate production signature-protected IPC. After matching digests, install the release APKs together and test the signature-protected Hold Fast/JARVIS bridge on the target tablet.

## Current limitation

The Gradle signing configuration and release workflows are prepared in source control, but signing is not active until the owner adds the four secrets. Repository secrets cannot be read or written through the current GitHub connection.
