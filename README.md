![WolfGuard AI Sentinel banner artwork with a cyan wolf and shield](docs/wolfguard.png)

# WolfGuard AI Sentinel 1.1.0

**[Download the Android APK](https://github.com/Black7i77/WolfGuard-AI-Sentinel/releases/download/v1.1.0/WolfGuard-AI-Sentinel-v1.1.0.apk)** · [Installer ZIP, source bundle and checksums](https://github.com/Black7i77/WolfGuard-AI-Sentinel/releases/tag/v1.1.0)

WolfGuard filters traffic locally, lets you isolate selected apps and shows traffic spikes as they happen. Starting the firewall replaces any active VPN in your Android profile. If you rely on another VPN, leave Sentinel off.

Experimental Android preview for ARM64 and x86-64, Android 10 or newer. This separate package (studio.wolf.sentinelai) starts with fresh settings. The test signature differs from Sentinel 1.0.0. Leave your existing app installed. Only one VPN can run per profile.

## Ghost traffic analysis

Start the port firewall and allow notifications for background alerts. Ghost learns from 30 valid sampling intervals, usually about half a minute. Tap the analysis card to read how it works. Check the Sniff tab for recent activity and review connection diagnostics before changing any rules.

Pulse.java fits an online mean and variance to each of three aggregate rates. After warm-up the model uses a moving baseline with a weight of 1/60 after 60 samples and limits how much individual spikes influence the mean. A signal needs a rise of over four estimated standard deviations with variance regularization and a minimum rate of 15 new relays, 6 blocked attempts or 5 setup failures per second. Sleep gaps above 3.5 seconds are skipped. A notification can appear at most once per minute. Stopping clears the model and latest signal.

This is a statistical anomaly detector. Updates, browsing and poor reception can trigger alerts. Steady or low-volume activity can be missed. No malware verdicts or automatic blocking from the model. The model does not read packet contents, app names or destinations. Static firewall rules still apply during learning.

## Build notes

This preview uses the two unmodified libsentinel.so binaries from the existing WolfGuard Sentinel 1.0.0 APK. Their matching source tree is included under engine. Run bash build.sh to compile from source with the tools listed below. To reuse binaries from the release source ZIP, extract its out/lib folder into this checkout. On Linux, run sha256sum -c native.sha256 and set SKIP_NATIVE=1 before building. The original Java namespace is retained for JNI. The older test records in tests/previous-* refer only to earlier builds.

## Check the firewall

Open Sentinel, start the firewall and choose Review active rules. Tap Check active rules to run the engine against IPv4 and IPv6 examples for every selected port. The check creates no remote connections and leaves your counters alone. It checks policy decisions only. It cannot prove that Android routed a particular app through the VPN.

Before relying on it, check ordinary web access on Wi-Fi and mobile data, disconnect via Stop and edit rules, verify Android shows the VPN disconnected, and confirm your settings survive restarting the app.

## Update and diagnose
 
Both the notification and in-app Stop actions explicitly release the VPN before requesting service shutdown. Use Rules > Stop and edit rules. If the mode stays active, open Android VPN settings and disconnect WolfGuard. A Stop button is also available on Sniff.

Start the port firewall, reproduce the problem and open Connection diagnostics before stopping. Copy summary is optional and places the snapshot on the system clipboard. It contains aggregate counts, elapsed time, last failure time, category, transport, IP family and a troubleshooting tip. It excludes addresses, ports, app names and payloads. No automatic reporting.

Setup failures count unsuccessful local endpoints or outbound socket setup. A successful UDP socket setup does not imply a reply. Failures after setup are outside these counters. For network-down, unavailable-address and network-unreachable errors, Sentinel can retry setup once after 400 ms. A two-second cooldown limits retries across the session. Payloads are never replayed. The retry counter tracks attempts and the recovery count tracks outbound sockets opened on retry.

## WolfSniff

Start the port firewall and tap Sniff. The graph measures IP bytes at the VPN interface, including overhead, blocked outbound packets and local responses. It is not a carrier usage meter. Both lines share an automatic scale. A warning appears on this tab if at least five setup failures occur between samples less than two seconds apart. It does not classify threats.

Show live details enables a 32-event memory buffer only while viewing this tab. It shows new attempts, port and IP blocks, and standard uncompressed single questions in visible UDP DNS on port 53. It cannot decode encrypted DNS or HTTPS. An attempt can fail. Tap a row to ask Android for the current socket owner. Short sessions may have ended, sockets can be reused and UIDs can be shared. DNS often belongs to the system resolver.

Block IP limits new TCP and UDP flows to that exact address until the firewall stops. This can disrupt unrelated services. Manage up to 64 addresses under Session IP blocks. Leaving Sniff clears the detail feed and keeps session rules. The copy button puts only five numeric counters with labels on the clipboard. No raw packets are saved. Avoid sharing screenshots containing sensitive DNS or IP information.

## First run

1. Use a spare phone or test profile. Keep Android security checks enabled. If you rely on an existing VPN, skip this test. Starting Sentinel replaces that VPN in the profile.
2. Open Rules and inspect the defaults. TCP destination ports 21, 23 and 445 are selected. This can block file sharing. Add a custom TCP or UDP destination port if needed.
3. Tap Start firewall and review the local VPN request. Notification permission is optional and lets you see the stop action.
4. Check normal browsing and the session counters. Stop the firewall before changing modes or rules. If connectivity breaks, use Stop in the app or disconnect Sentinel in Android VPN settings.
5. In Security, review app permissions or open Google's device list. Unexpected Google prompts should be denied in Google's own interface.

## What each mode covers

- Port firewall uses Android VpnService and a Go relay built with gVisor. It routes IPv4 and IPv6 through a local interface. Sentinel excludes its own UID so its relay sockets use the underlying network. Permitted TCP and UDP flows connect straight to their destinations. The VPN adds no encryption. Existing TLS remains in the application. No remote VPN endpoint or telemetry.
- App isolation sends traffic from selected launcher apps into a local discard interface. Shared Android UIDs can affect other apps. The port firewall is inactive during isolation.
- Network pause drops all packets routed into this VPN. This can interrupt online calls, messages and alerts. Tap Stop to restore access.

Only one mode runs at a time. Android may exempt system traffic, other profiles and local routes. A disconnected VPN, a stopped process or reboot ends protection. This build does not implement always-on or fail-closed operation. Do not rely on it for containment.

Unsupported protocols including ICMP are dropped inside the tunnel. Link-local and multicast flows are unsupported. DNS uses Android defaults. The engine limits concurrent flows to 384. Network changes, idle timeouts and resource limits can interrupt apps. Session counters track flow decisions in firewall mode and packets in drop modes. Counts can include retries and do not identify attacks. The six most recent block entries show time, reason and port when available. No destinations or packet contents are saved. Rules and selected package names persist in local preferences.

The account links open Google. No phishing feed, malware scanner or account monitoring is included.

## Validation

The signed APK installed and displayed its dashboard on an Android 11 x86-64 emulator. Android Settings became unresponsive during testing. The native engine passed synthetic packet checks, including a UDP port block. Full VPN routing, notification delivery and physical device behaviour remain unverified. See [the recorded test output](tests/Android11-JNI.txt).

Run bash tests/model.sh with JDK 21 to check stable samples, three spike types, long gaps, counter resets and summary formatting. The preview is experimental. It has not been independently audited or tested on a physical ARM64 phone.

## Rebuild

Use Linux x86-64, Bash, zip, JDK 21, Go 1.25.6, Android SDK platform 35, Build Tools 35.0.0 and NDK r27c. Go downloads pinned modules on first build. See assets/NOTICES.txt for licences. Supply your own test key. Builds signed with different keys require uninstalling the old build first, which removes its data.

```sh
export PATH="$ANDROID_HOME/build-tools/35.0.0:$PATH"
export ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
export NDK="$ANDROID_HOME/ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64"
export KEYSTORE="$HOME/sentinel-test.p12"
keytool -genkeypair -alias sentinel -keyalg RSA -keysize 3072 -validity 3650 -keystore "$KEYSTORE" -dname "CN=Sentinel Test"
read -rsp 'Keystore password ' STOREPASS
export STOREPASS
bash build.sh
unset STOREPASS
```

Output is out/Sentinel.apk. The signing key is private and excluded from this archive.

## Licence

The [WolfGuard-AI-Sentinel Non-Commercial Licence 1.0](LICENSE) covers original code and documentation. You may use, modify and share covered material free of charge for non-commercial personal or educational purposes under its terms. Commercial use requires prior written permission.

The licence excludes pre-existing binaries and releases, artwork, branding, models and third-party material. See [third-party notices](assets/NOTICES.txt).
