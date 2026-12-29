---
layout: home

hero:
  name: "Telos Launcher"
  text: "Built-in apps, privacy and search"
  tagline: Search-focused launcher with built-in phone, messages, files, media, store and freezer
  actions:
    - theme: brand
      text: Get Started
      link: /docs/user-guide/
    - theme: alt
      text: GitHub Releases
      link: https://github.com/koukomin/Telos-Launcher/releases
    - theme: alt
      text: Add to Obtainium
      link: https://obtainium.imranr.dev/add?url=https://github.com/koukomin/Telos-Launcher

features:
  - icon: 🔍
    title: Search-focused
    text: Find apps, contacts, files, calendar events, calculations, unit conversions and web results from one place.

  - icon: 📞
    title: Phone & Messages
    text: Built-in phone with dialer, call recording, screening and SIP; built-in SMS and MMS messenger.

  - icon: 📁
    title: Files & Media
    text: Built-in file manager, photo viewer, music, video and radio players, document viewer and PDF tools.

  - icon: ❄️
    title: Smart Freeze
    text: Freeze apps through Shizuku, root or Island, and launch them instantly when you need them.

  - icon: 🛍️
    title: Store & System
    text: App installer and updater (GitHub, F-Droid), CPU/RAM telemetry, built-in Shizuku server and AppOps.

  - icon: 🎨
    title: Customizable
    text: Presets, themes, custom icon packs, fonts, shapes, widgets and a flexible home screen grid.

  - icon: 💻
    title: Desktop VM & Linux DE
    text: Experimental desktop VM for Windows, macOS and Linux, plus a native Linux session. Check the release assets and setup guide for available builds and runtime requirements.
    link: /docs/user-guide/desktop-and-linux
  - icon: 🎬
    title: Media
    text: Listen, Watch and Live in one app — local files, YouTube, TV, Stremio Fork (deep links, calendar, continue watching), NextLib decoders.
  - icon: ✉️
    title: Ermis
    text: IMAP/SMTP mail with TLS, conversations, drafts and optional Google/microG consent.
    link: /docs/user-guide/telos/ermis/
  - icon: 🛡️
    title: Privacy and crash guard
    text: No tracking by default, and a crash guard that keeps the launcher usable if something goes wrong.
    link: /docs/user-guide/

---

<script setup>
  import { withBase } from 'vitepress'
  import Footer from '.vitepress/theme/Footer.vue'
  const shots = [
    { src: '/img/telos-development-01-launcher.webp', caption: 'Launcher home & search' },
    { src: '/img/telos-development-13-phone.webp', caption: 'Built-in Phone' },
    { src: '/img/telos-development-14-messages.webp', caption: 'Built-in Messages' },
    { src: '/img/telos-development-06-files.webp', caption: 'Telos Files' },
    { src: '/img/telos-development-21-network.webp', caption: 'Telos Network' },
    { src: '/img/telos-development-07-store.webp', caption: 'Telos Store' },
    { src: '/img/telos-development-02-media-listen.webp', caption: 'Telos Media' },
    { src: '/img/telos-development-22-system.webp', caption: 'Telos System' },
    { src: '/img/telos-development-24-camera.webp', caption: 'Telos Camera' },
    { src: '/img/telos-development-30-settings.webp', caption: 'Telos Settings' },
  ]
</script>

<div class="telos-shot-grid">
  <figure v-for="shot in shots" :key="shot.src">
    <a :href="withBase(shot.src)"><img :src="withBase(shot.src)" :alt="shot.caption" loading="lazy" width="1080" height="2400" /></a>
    <figcaption>{{ shot.caption }}</figcaption>
  </figure>
</div>

[View all 30 development screenshots and capture details](/docs/user-guide/telos/screenshots).

<div class="telos-story">

## Latest improvements

<!-- coderabbit-ai-generated:v1 -->

<!-- coderabbit-ai-generated-section:v1:30434b2fff3cde1a2e0b4b2ea861a0e700fd1574e89106feabb6deb2ae1a75d1 -->

- **[Contacts](/docs/user-guide/telos/contacts/):** a separate address book with groups, vCards, duplicate review and optional online lookups. Match a selected email to a public Gravatar profile and review missing details before saving.
- **[Keyboard](/docs/user-guide/telos/keyboard/):** 47 direct typing layouts, a chooser for Chinese, Japanese and Korean composition, and System default, Light, Dark and Telos appearance options.
- **[Media](/docs/user-guide/telos/media/):** unified source and shared Media settings, faster YouTube startup, drawer playlist playback, Stremio encrypted multi-account switching with accessible audio/subtitle defaults and free-space HTTP cache cleanup, plus verified TV & radio artwork recovery. **[Video and Stremio Fork](/docs/user-guide/telos/video/library-player)** share thin-line controls, speed presets and credit skipping on supported videos.
- **[Weather](/docs/user-guide/integrations/weather), [Viewer](/docs/user-guide/telos/photos/viewer-editor) & [Camera](/docs/user-guide/telos/camera/):** animated forecast map layers, 24-hour charts, hourly detail view by tap, daily AQI, saved cities and refreshed ongoing notifications; photo perspective correction, drawing/text/emoji markup, grouped editor tool strip, redo and export options; dedicated Camera QR/barcode scanner and creative video recovery.
- **[System](/docs/user-guide/telos/system/) and [Network](/docs/user-guide/telos/network/):** launcher-only updates can reconnect to the running built-in Shizuku server, Network lets you stop the VPN while it connects, and Tor/WireGuard expose proxy-only HTTPS text readers.
- **[Backup and recovery](/docs/user-guide/telos/launcher/full-snapshot):** set up a backup folder or choose an existing backup during first launch.
- **[Store](/docs/user-guide/telos/store/):** find emulator projects under Recommended. Frozen-app updates remain opt-in, with recovery after temporary thawing when the selected installer requires it.
- **[Freeze Manager](/docs/user-guide/telos/freeze/backends-profiles):** verify Disable and Suspend against device state and restore saved user/system groups with Unfreeze all and Freeze again.

<!-- /coderabbit-ai-generated:v1 -->

## The story behind Telos

Telos started as a personal project, and I want to be upfront about how it was made: **I built it with zero coding knowledge.** All of the development was done with AI assistants — [ChatGPT](https://chatgpt.com), [Claude](https://claude.ai), Grok and Gemini. I couldn't have written this software by hand. What I could do was describe what I wanted, test each build on my own phone, and keep iterating with the AI until it worked. In that sense Telos is as much an experiment in AI-assisted development as it is a launcher.

It all comes down to one missing feature. I was already a happy user of [Kvaesitso](https://github.com/MM2-0/Kvaesitso), which I think is an excellent launcher. But a few things I really wanted weren't there — above all **freezing apps and launching frozen apps straight from the launcher.** For me that is the single most important feature, for two reasons:

1. **Battery life and RAM.** Apps that run in the background — social media, shopping, games — eat up battery and memory even when you're not using them. Freezing them stops them completely until you need them.
2. **App overload.** Having dozens of icons on your home screen or in your app drawer makes your phone feel cluttered. When apps are frozen, they're out of the way until you search for them.

When I searched for a solution, I found a few third-party freezer tools, but none of them integrated nicely with a launcher. You'd have to open the freezer app, unfreeze, launch, and then remember to freeze again later. I wanted something seamless: search for an app, tap it, it unfreezes and opens; when you're done, it freezes itself back.

So I decided to try building it myself — or rather, with AI. I took Kvaesitso's source code as a base, and step by step, prompt by prompt, added the freeze integration. Once that worked, I kept going: I added a built-in file manager, media players, a phone app, messages, an app store, a PDF tools suite, a network manager, and more. What started as "Kvaesitso with a freezer" grew into Telos: a complete, self-contained launcher environment.

Everything is open source under the GPLv3 license. If you're curious, the source code is on [GitHub](https://github.com/koukomin/Telos-Launcher).

</div>

<Footer />

<style>
.telos-shot-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 16px;
  margin: 32px 0;
}
.telos-shot-grid figure {
  margin: 0;
  text-align: center;
}
.telos-shot-grid img {
  border-radius: 12px;
  border: 1px solid var(--vp-c-divider);
  box-shadow: 0 4px 12px rgba(0,0,0,0.15);
  transition: transform .2s, box-shadow .2s;
}
.telos-shot-grid img:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 20px rgba(0,0,0,0.25);
}
.telos-shot-grid figcaption {
  margin-top: 8px;
  font-size: 0.85em;
  color: var(--vp-c-text-2);
}
.telos-story {
  margin: 40px 0;
  line-height: 1.7;
}
.telos-story h2 {
  border-top: 1px solid var(--vp-c-divider);
  padding-top: 24px;
}
.telos-story ol {
  padding-left: 20px;
}
.telos-story li {
  margin-bottom: 8px;
}
</style>
