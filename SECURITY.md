# Security Policy

## Scope

CalmaPhone (`org.calmaphone.app`) operates with elevated privileges on `deviceOwner` installations (Device Owner, InCallService, NotificationListenerService) and manages user safety controls (PIN gate, anti-scam call screening, signed OTA verification).

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities.

Instead, report vulnerabilities privately through **GitHub Security Advisories** on:
`https://github.com/mapons/calmaPhone/security/advisories/new`

Please include:
- Affected flavor (`play` or `deviceOwner`) and Android version
- Steps to reproduce or proof of concept
- Potential security impact (e.g. PIN bypass, OTA signature verification bypass, unintended permission exposure)

## Build Transparency

- Official release builds are **not obfuscated** (`isMinifyEnabled = false`, no string encryption) so anyone can inspect and verify compiled APKs.
- Device Owner OTA manifests are verified with detached ECDSA P-256 signatures plus APK SHA-256 before installation.
