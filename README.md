# G2Ray Control (Android & Windows)

Self-hosted Xray-core client and Codespaces controller for **Android** and **Windows**, featuring a clean Celestial Pearl-Orb UI, multi-account quota balancing, optional VLESS relay chaining, region switching, delayed auto-stop, LAN proxy sharing, and native Windows TUN mode.

> **Disclaimer:** This project is provided strictly **for educational and self-hosted research purposes only**. Users are responsible for complying with all applicable laws and the Terms of Service of any cloud provider they use (including GitHub Codespaces).

---

## Features / امکانات

- **Android (`android/`, Kotlin + Jetpack Compose + `AndroidLibXrayLite`)**
  - Embedded Xray-core VPN tunnel + local SOCKS5 (`:10808`) & HTTP (`:10809`) proxy
  - LAN / Hotspot sharing toggle (`0.0.0.0` binding + detected LAN IPv4 display)
  - Multi-account GitHub switching & monthly quota progress bar
  - Auto-provisioning of private Codespace nodes & region selector (`EuropeWest`, `UsEast`, `UsWest`, `SoutheastAsia`)
  - Multi-account balancer (`SINGLE`, `SMART_QUOTA`, `MULTI_XRAY` leastPing)
  - Optional VLESS relay import (file, subscription URL, paste)
  - Configurable delayed server stop (default 5 minutes)

- **Windows (`windows/`, Go + WebView2 + Embedded Xray-core + Wintun)**
  - Single portable standalone executable (`G2Ray-Control.exe`) — embeds `xray.exe` and `wintun.dll`
  - **System Proxy Mode** (auto-sets and restores Windows registry proxy cleanly)
  - **TUN Mode** (native Wintun adapter, `/1` split IPv4 routes, physical NIC `sockopt.interface` binding, bootstrap `dns-out`)
  - **LAN Sharing** (`0.0.0.0:10808/10809` + built-in UAC firewall button)
  - Explicitly ignores inherited `HTTP_PROXY`/`HTTPS_PROXY` environment variables so it never depends on external local proxies (such as port `2080`)
  - Full feature parity with Android (multi-account, auto-provisioning, region switcher, balancer, VLESS relays, grace stop)

---

## Repository Layout

```text
.
├── .github/workflows/build.yml   # Automated CI builds for Windows & Android
├── .gitignore
├── LICENSE                       # MIT License
├── README.md
├── scripts/
│   ├── fetch-deps.ps1            # Downloads binary deps on Windows
│   └── fetch-deps.sh             # Downloads binary deps on Linux/macOS
├── android/                      # Android app source (Kotlin / Compose)
└── windows/                      # Windows desktop app source (Go / WebView2 / UI)
```

---

## Quick Start

### 1. Fetch External Binary Dependencies

Large binaries are intentionally excluded from Git history. Run the helper script once before building:

**Windows (PowerShell):**
```powershell
powershell -ExecutionPolicy Bypass -File scripts\fetch-deps.ps1
```

**Linux / macOS:**
```bash
bash scripts/fetch-deps.sh
```

This downloads:
- `android/app/libs/libv2ray.aar` (`2dust/AndroidLibXrayLite v26.12.2`)
- `windows/embedded/xray.exe.gz` (`XTLS/Xray-core v26.3.27`)
- `windows/embedded/wintun.dll.gz` (`wintun.net v0.14.1 amd64`)

### 2. Build Windows Portable Executable

Requires **Go 1.26+** (on Windows, no CGo/gcc required):

```powershell
cd windows
go test -v ./...
go build -trimpath -ldflags="-H windowsgui -s -w" -o G2Ray-Control.exe .
```

### 3. Build Android APK

Requires **JDK 17+**, **Android SDK (API 36)**, and **Gradle 8.14+**:

```bash
cd android
gradle assembleRelease
```

#### Optional Release Signing (Android)

If no signing configuration is supplied, `release` falls back cleanly to the debug keystore so anyone can build immediately. To sign with your own release keystore, either create `android/keystore.properties` (gitignored):

```properties
storeFile=my-release.jks
storePassword=CHANGE_ME
keyAlias=my-key
keyPassword=CHANGE_ME
```

Or pass environment variables: `G2RAY_KEYSTORE_PATH`, `G2RAY_STORE_PASSWORD`, `G2RAY_KEY_ALIAS`, `G2RAY_KEY_PASSWORD`.

---

## راهنمای کوتاه فارسی

- این مخزن صرفاً **برای اهداف آموزشی و استفاده شخصی (self-hosted)** منتشر شده است.
- هیچ توکن گیت‌هاب، رمز عبور، کلید امضا یا فایل باینری حجیم در سورس قرار ندارد.
- پیش از بیلد، اسکریپت `scripts/fetch-deps.ps1` (ویندوز) یا `scripts/fetch-deps.sh` (لینوکس/مک) را اجرا کنید تا `libv2ray.aar`، `xray.exe.gz` و `wintun.dll.gz` دانلود شوند.
- پس از push کردن روی گیت‌هاب، فایل `.github/workflows/build.yml` به‌صورت خودکار هر دو نسخه **Windows Portable `.exe`** و **Android `.apk`** را می‌سازد.

---

## Credits

- Based on the original Codespaces Xray proxy concept from [amircloner/g2ray](https://github.com/amircloner/g2ray).
- Built with [XTLS/Xray-core](https://github.com/XTLS/Xray-core), [2dust/AndroidLibXrayLite](https://github.com/2dust/AndroidLibXrayLite), and [Wintun](https://www.wintun.net/).

<sub>ایده اولیه راه‌اندازی Xray روی GitHub Codespaces برگرفته از پروژه [amircloner/g2ray](https://github.com/amircloner/g2ray) است.</sub>

---

## Disclaimer / سلب مسئولیت

This software is provided strictly for **educational, research, and personal self-hosted networking purposes**. Users are solely responsible for ensuring that their use of this tool complies with the laws and regulations of their country or jurisdiction, as well as the Terms of Service of any third-party cloud provider (including GitHub). The authors and contributors do **not** encourage or endorse unlawful use, accept **no liability** for any misuse, damages, account suspensions, or legal consequences arising from its use, and provide this software **"AS IS"** without warranty of any kind.

<sub>این نرم‌افزار صرفاً برای **اهداف آموزشی، پژوهشی و مدیریت شخصی شبکه‌های خودمیزبان (Self-Hosted)** ارائه شده است. مسئولیت رعایت قوانین و مقررات کشور محل سکونت و همچنین شرایط استفاده (Terms of Service) سرویس‌دهندگان شخص ثالث (از جمله گیت‌هاب) تماماً بر عهده‌ی کاربر است. توسعه‌دهندگان و مشارکت‌کنندگان هیچ‌گونه استفاده غیرقانونی را تشویق یا تأیید نمی‌کنند، هیچ مسئولیتی در قبال سوءاستفاده، خسارات، مسدود شدن حساب‌های کاربری یا پیامدهای قانونی نمی‌پذیرند و این پروژه بدون هیچ‌گونه ضمانتی و «همان‌گونه که هست» (AS IS) منتشر شده است.</sub>
