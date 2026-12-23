# Changelog

## Unreleased

### Documentation

- README: the PAM Native row of the requirements table says 1.53.1 to < 2.0.0, the range of
  `pam-native.plugin.json`. It said 1.46.0 to < 2.0.0, so a project on an older core read that the
  plugin was compatible and Composer and `pam` refused it (push-in/pam-team#147).

## 0.5.3 - 2026-12-16

- Fixed: iOS shares keep reaching `IncomingShares::listen()` after a reload (`App::reload()`, hot reload, crash recovery). A reload restarts PHP but not the process, so the listener the new PHP request registered failed with "Only one incoming-share listener can wait at a time" and the next share went to the request that no longer exists. A new wait now replaces the stale one, as in PAM Native's `Linking`; Android already dropped the stale wait on reload.

## 0.5.2 - 2026-12-15

- iOS: privacy manifests for the app target (App Group defaults and the timestamps of the shares it sweeps) and the `PamShareExtension` extension (App Group defaults): `UserDefaults` `1C8F.1` and `FileTimestamp` `C617.1` in `ios/Resources`; `UserDefaults` `1C8F.1` in `ios/ShareExtensionResources` (push-in/pam-team#740). Reading or writing an App Group
  suite is a required reason API that the app's own manifest does not cover (its `CA92.1` is for the
  app's own defaults), and an app extension needs its own `PrivacyInfo.xcprivacy`; without them App
  Store Connect rejects the upload (ITMS-91053). `tests/privacy-manifests.php` checks every bundle the
  plugin adds against the required reason APIs its Swift calls.

## 0.5.1 - 2026-12-14

- Security: Android copies a shared stream only when it is a `content://` URI of a file the app does not own. Any app could send the exported `PamActivity` a SEND intent whose stream pointed at the app's own private files (a `file://` path, or a URI of one of its own providers), and the plugin copied them into the share flow as if the user had shared them. Such a share now fails with `IncomingShareError::CopyFailed` (IncomingShares) or a failed drain (ShareInbox), and no file is kept. Shares from the gallery, the file manager or other apps are unchanged.
- Tests: an Android Gradle harness (`android/`) builds, lints and tests the module, with instrumented share tests on an emulator.

## 0.5.0 - 2026-11-18

- Fixed: shared files live in imports/incoming/<eventId>/; IncomingShares::release() deletes them and files older than retentionHours (default 24) are swept on start.

## 0.4.8 - 2026-11-18

- Tests: the PAM Native range check follows the requirement in composer.json
  (the manifest minimum must equal it, below 2.0.0) instead of a hardcoded
  version. The previous release raised the requirement to 1.53.1 and kept the
  old expectation, so `composer test` failed and blocked the PAM Native
  release certification.

## 0.4.7 - 2026-11-17

- Android 7.0/7.1 support: the plugin declares minSdk 24 and every newer Android API it uses has a version check and fallback. Requires PAM Native 1.53.1 or later.

## 0.4.6 - 2026-11-08

- Os contratos PHP carregam o PAM Native instalado pelo Composer (ou o checkout
  indicado em `PAM_NATIVE_PHP_ROOT`) em vez de supor um checkout irmão
  `pam-native`; passam numa instalação Composer isolada. Sem mudança de runtime.

## 0.4.5 - 2026-10-31

- Android: arquivos compartilhados são copiados para o sandbox privado (`pam-files/imports/`) e o `path` do `FileReference` é relativo, como no iOS. O caminho absoluto do cache não resolvia como `pam-file://`, então vídeos compartilhados abriam pretos, sem prévia nem miniaturas.

## 0.4.4 - 2026-10-29

- Android: identificador estável por intent e marcador de consumo impedem reentrega em recriação da Activity.
- Cópia em streaming fora da main thread, com limite por arquivo (300 MiB por padrão), falhas tipadas e remoção de cópias parciais.
- Limites configuráveis pelo app antes da cópia: 20 itens e 1 quando houver vídeo por padrão.
- PHP: `IncomingShare::eventId`, `IncomingShareLimits` e `IncomingShareException` com enum inteiro `IncomingShareError`.
- Testes JVM de streaming, limites e identidade; contratos PHP de configuração, erros e continuidade do listener após falha.

## 0.4.3 - 2026-10-28

- Android: `IncomingShareModule` has a `(Context)` constructor, which the
  generated plugin registry calls; 0.4.1 failed to build in a real app.
- 0.4.2 was cut from the wrong base (0.3.1) and is withdrawn; use 0.4.3.

## 0.4.1

- Include the process host provider manifest so cold/warm Android intents reach IncomingShares.

## 0.4.0

- Owns the optional incoming shares capability extracted from the 1.46 core.
- Preserves PHP aliases and native contracts during migration.


## 0.3.1 - 2026-10-06

- Stop requiring the `plugins.share.v1` capability: the PAM Native PHP
  runtime does not list it, so 0.3.0 failed plugin discovery at startup
  ("requires unavailable capabilities"). PAM Native 1.16 is still enforced by
  Composer and `pamNative.minimum`.

## 0.3.0 - 2026-10-06

- Accepted share types are configurable per app with `plugins.shareExtension`
  (`accept`, `multiple`) in `pam-native.json`, read at prepare/build time.
  Android intent filters (`SEND`, and `SEND_MULTIPLE` only for `multiple`
  types) and the iOS Share Extension `NSExtensionActivationRule` are
  generated from it instead of being hardcoded to `*/*`, so an app that only
  handles media is no longer offered for PDFs.
- The default stays `*/*`, several items at once, with the same iOS counts.
- Requires PAM Native 1.16. The manifest fragment with
  the `*/*` filters and the hardcoded activation rule are removed.
- The example accepts text, images and videos.

## 0.2.2 - 2026-10-04

- Copy incoming iOS file URLs into the App Group inbox and preserve the source
  title, original filename, and a stable identifier for each share.
- Clarify that the core `IncomingShares` API imports files into the application
  sandbox, while `ShareInbox` exposes raw App Group file tokens on iOS.

## 0.2.1 - 2026-08-25

- Accept the PAM Native 1.x runtime and plugin contract.

## 0.2.0 - 2026-08-23

- Support the PAM Native 0.8 line on PHP 8.5.

## 0.1.2 - 2026-08-24

- Expand the plugin contract through the complete pre-1.0 PAM Native line.

## 0.1.1 - 2026-08-24

- Certify PAM Native 0.9.1 while preserving the supported 0.8 line.

## 0.1.0 - 2026-08-01

- Initial public release of the documented PAM Native package contract.
- Add bounded input validation, sequential integer protocol enums, automated
  package tests, and PHP 8.4/8.5 continuous integration.
