 [app]
title = KYRON FLOW
package.name = kyronflow
package.domain = org.kyronflow
source.dir = .
source.include_exts = py,kv,png,jpg,atlas
version = 0.1.0
requirements = python3,kivy==2.3.1
orientation = portrait
fullscreen = 0

[buildozer]
log_level = 2
warn_on_root = 1

[app:android]
android.api = 35
android.minapi = 23
android.ndk_api = 23
android.archs = arm64-v8a
android.accept_sdk_license = True
