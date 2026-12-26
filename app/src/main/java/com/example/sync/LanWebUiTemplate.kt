package com.example.sync

/**
 * Self-contained minimal Notesnook-style E2E LAN Web UI served directly from the Android device.
 *
 * Security & Compatibility:
 * - Zero plaintext ever leaves the browser tab.
 * - Uses native Web Crypto API (`crypto.subtle`) on Secure Contexts (HTTPS / localhost).
 * - Automatically falls back to a cryptographically exact pure-JS PBKDF2-HMAC-SHA256 (100k iter)
 *   + AES-256-GCM (NIST SP 800-38D) engine on plain `http://192.168.x.x:8473` LAN URLs where
 *   browsers disable `window.crypto.subtle`.
 */
object LanWebUiTemplate {
    fun buildHtml(deviceAlias: String, vaultFingerprint: String): String {
        val safeAlias = deviceAlias.replace("<", "").replace(">", "").replace("\"", "")
        val safeFp = vaultFingerprint.replace("<", "").replace(">", "").replace("\"", "")
        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<meta name="theme-color" content="#FF6611">
<link rel="manifest" href="/manifest.webmanifest">
<link rel="icon" href="/icon.svg" type="image/svg+xml">
<title>NetNot</title>
<style>
  :root {
    --bg: #0a0a0c;
    --sidebar: #111114;
    --list: #131317;
    --surface: #18181d;
    --hover: #1e1e24;
    --active: #25252d;
    --border: #222229;
    --ink: #f4f4f6;
    --muted: #8e8e98;
    --dim: #5a5a64;
    --accent: #ff6611;
    --green: #22c97a;
    --lilac: #df7ae6;
    --danger: #e5484d;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body { height: 100%; background: var(--bg); color: var(--ink); overflow: hidden; }
  body {
    font-family: -apple-system, BlinkMacSystemFont, "Inter", "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
    font-size: 14px;
    line-height: 1.5;
    -webkit-font-smoothing: antialiased;
  }
  .hidden { display: none !important; }

  /* ===== Unlock View ===== */
  .unlock-wrap {
    height: 100vh;
    display: flex;
    align-items: center;
    justify-content: center;
    padding: 20px;
  }
  .unlock-card {
    width: 100%;
    max-width: 400px;
    background: var(--sidebar);
    border-radius: 22px;
    padding: 28px 24px;
    display: flex;
    flex-direction: column;
    gap: 16px;
  }
  .unlock-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
  }
  .brand {
    display: flex;
    align-items: center;
    gap: 9px;
    font-size: 17px;
    font-weight: 700;
    letter-spacing: -0.2px;
  }
  .dot {
    width: 8px;
    height: 8px;
    border-radius: 50%;
    background: var(--accent);
    display: inline-block;
    flex-shrink: 0;
  }
  .dot.ok { background: var(--green); }
  .dot.warn { background: var(--accent); }
  .alias-pill {
    font-size: 12px;
    color: var(--muted);
    background: var(--surface);
    padding: 4px 10px;
    border-radius: 999px;
  }
  .unlock-sub {
    font-size: 13px;
    color: var(--muted);
    line-height: 1.45;
  }
  .phrase-input {
    width: 100%;
    background: var(--surface);
    color: var(--ink);
    border: 1px solid transparent;
    border-radius: 14px;
    padding: 13px 14px;
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 13px;
    line-height: 1.5;
    resize: none;
    outline: none;
    transition: border-color 0.15s;
  }
  .phrase-input:focus { border-color: var(--accent); }
  .btn-primary {
    width: 100%;
    background: var(--accent);
    color: #fff;
    border: none;
    border-radius: 14px;
    padding: 12px 16px;
    font-family: inherit;
    font-size: 14px;
    font-weight: 600;
    cursor: pointer;
    transition: opacity 0.15s;
  }
  .btn-primary:hover { opacity: 0.92; }
  .btn-primary:disabled { opacity: 0.5; cursor: wait; }
  .status-line {
    font-size: 12.5px;
    color: var(--muted);
    min-height: 18px;
  }
  .status-line.err { color: var(--danger); }
  .status-line.ok { color: var(--green); }
  .qr-pair-box {
    display: flex;
    flex-direction: column;
    align-items: center;
    gap: 12px;
  }
  .qr-frame {
    width: 240px;
    height: 240px;
    background: #ffffff;
    border-radius: 18px;
    padding: 12px;
    display: flex;
    align-items: center;
    justify-content: center;
    box-shadow: 0 8px 28px rgba(0, 0, 0, 0.35);
  }
  .qr-frame svg {
    width: 216px;
    height: 216px;
    display: block;
  }
  .qr-placeholder {
    color: #5a5a64;
    font-size: 12.5px;
    text-align: center;
    padding: 12px;
  }
  .btn-secondary {
    background: var(--surface);
    color: var(--ink);
    border: 1px solid var(--border);
    border-radius: 12px;
    padding: 9px 16px;
    font-family: inherit;
    font-size: 13px;
    font-weight: 500;
    cursor: pointer;
    transition: background 0.15s, border-color 0.15s;
  }
  .btn-secondary:hover { background: var(--hover); border-color: var(--dim); }
  .btn-secondary:disabled { opacity: 0.5; cursor: wait; }
  .manual-divider {
    border-top: 1px solid var(--border);
    padding-top: 12px;
    display: flex;
    justify-content: center;
  }
  .manual-toggle {
    background: transparent;
    border: none;
    color: var(--muted);
    font-family: inherit;
    font-size: 12.5px;
    font-weight: 500;
    cursor: pointer;
    padding: 4px 8px;
    border-radius: 8px;
  }
  .manual-toggle:hover { color: var(--ink); background: var(--hover); }
  .manual-section {
    display: flex;
    flex-direction: column;
    gap: 10px;
  }

  /* ===== Workspace (Compact Top-Bar + Notes List + Markdown Editor + Headings Outline) ===== */
  .app {
    display: flex;
    flex-direction: column;
    height: 100vh;
    width: 100vw;
    overflow: hidden;
  }

  /* Compact Top Nav Bar */
  .topbar {
    height: 44px;
    padding: 0 12px;
    background: var(--sidebar);
    border-bottom: 1px solid var(--border);
    display: flex;
    align-items: center;
    gap: 10px;
    flex-shrink: 0;
  }
  .topbar-brand {
    display: flex;
    align-items: center;
    gap: 7px;
    font-weight: 700;
    font-size: 13.5px;
    letter-spacing: -0.2px;
    color: var(--ink);
    flex-shrink: 0;
    padding-right: 6px;
    border-right: 1px solid var(--border);
  }
  .topbar-nav {
    display: flex;
    align-items: center;
    gap: 3px;
    flex-shrink: 0;
  }
  .topbar-tags {
    display: flex;
    align-items: center;
    gap: 4px;
    flex: 1;
    min-width: 0;
    overflow-x: auto;
    padding: 0 4px;
    scrollbar-width: none;
  }
  .topbar-tags::-webkit-scrollbar { display: none; }
  .topbar-right {
    display: flex;
    align-items: center;
    gap: 6px;
    flex-shrink: 0;
  }
  .topbar-alias {
    font-size: 11px;
    color: var(--dim);
    padding: 0 4px;
  }
  .icon-btn {
    background: transparent;
    border: none;
    color: var(--muted);
    width: 28px;
    height: 28px;
    border-radius: 8px;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    cursor: pointer;
    transition: background 0.15s, color 0.15s;
  }
  .icon-btn:hover { background: var(--hover); color: var(--ink); }
  .icon-btn.active { color: var(--accent); background: rgba(255, 102, 17, 0.12); }
  .icon-btn.danger:hover { color: var(--danger); background: rgba(229, 72, 77, 0.12); }

  .nav-item {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 5px 10px;
    border-radius: 8px;
    color: var(--muted);
    font-size: 12.5px;
    font-weight: 500;
    cursor: pointer;
    border: none;
    background: transparent;
    white-space: nowrap;
    transition: background 0.12s, color 0.12s;
  }
  .nav-item:hover { background: var(--hover); color: var(--ink); }
  .nav-item.active { background: var(--active); color: var(--ink); }
  .nav-left { display: inline-flex; align-items: center; gap: 5px; }
  .nav-count { font-size: 11px; color: var(--dim); }
  .tag-nav { padding: 4px 9px; font-size: 11.5px; border-radius: 999px; }
  .tag-nav.active { color: var(--lilac); background: rgba(223, 122, 230, 0.12); }

  /* Main Body Row under Top Bar */
  .workspace-body {
    flex: 1;
    display: flex;
    min-height: 0;
    overflow: hidden;
  }

  /* Compact Left Note List */
  .list-pane {
    width: 240px;
    background: var(--list);
    border-right: 1px solid var(--border);
    display: flex;
    flex-direction: column;
    flex-shrink: 0;
  }
  .list-head {
    padding: 8px 9px;
    display: flex;
    align-items: center;
    gap: 6px;
    border-bottom: 1px solid var(--border);
  }
  .search-box {
    flex: 1;
    background: var(--surface);
    color: var(--ink);
    border: none;
    border-radius: 8px;
    padding: 6px 9px;
    font-family: inherit;
    font-size: 12.5px;
    outline: none;
    min-width: 0;
  }
  .search-box::placeholder { color: var(--dim); }
  .btn-new {
    width: 29px;
    height: 29px;
    border-radius: 8px;
    background: var(--accent);
    color: #fff;
    border: none;
    font-size: 18px;
    line-height: 1;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    flex-shrink: 0;
  }
  .btn-new:hover { opacity: 0.9; }
  .notes-scroll {
    flex: 1;
    overflow-y: auto;
    padding: 6px;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .note-row {
    padding: 7px 9px;
    border-radius: 9px;
    cursor: pointer;
    display: flex;
    flex-direction: column;
    gap: 2px;
    border-left: 2px solid transparent;
    transition: background 0.12s;
  }
  .note-row:hover { background: var(--hover); }
  .note-row.active {
    background: var(--active);
    border-left-color: var(--accent);
  }
  .note-row-title {
    font-size: 12.5px;
    font-weight: 600;
    color: var(--ink);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .note-row-title.done { text-decoration: line-through; color: var(--muted); }
  .note-row-preview {
    font-size: 11.5px;
    color: var(--muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    line-height: 1.3;
  }
  .note-row-meta {
    display: flex;
    align-items: center;
    gap: 6px;
    font-size: 10.5px;
    color: var(--dim);
    margin-top: 1px;
    overflow: hidden;
    white-space: nowrap;
  }
  .note-row-tag { color: var(--lilac); }
  .empty-list {
    padding: 36px 16px;
    text-align: center;
    color: var(--dim);
    font-size: 13px;
  }

  /* Right Editor Pane */
  .editor-pane {
    flex: 1;
    background: var(--bg);
    display: flex;
    flex-direction: column;
    min-width: 0;
  }
  .editor-top {
    height: 52px;
    padding: 0 18px;
    border-bottom: 1px solid var(--border);
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    flex-shrink: 0;
  }
  .editor-tools {
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .type-pill {
    background: var(--surface);
    color: var(--muted);
    border: none;
    border-radius: 999px;
    padding: 5px 11px;
    font-family: inherit;
    font-size: 12px;
    font-weight: 600;
    cursor: pointer;
    transition: background 0.12s, color 0.12s;
  }
  .type-pill:hover { color: var(--ink); background: var(--hover); }
  .type-pill.task { color: var(--accent); background: rgba(255, 102, 17, 0.14); }
  .save-pill {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    font-size: 12px;
    color: var(--muted);
  }
  .editor-scroll {
    flex: 1;
    overflow-y: auto;
    padding: 32px 24px 64px;
    display: flex;
    justify-content: center;
  }
  .editor-inner {
    width: 100%;
    max-width: 720px;
    display: flex;
    flex-direction: column;
    gap: 12px;
  }
  .title-input {
    width: 100%;
    background: transparent;
    border: none;
    color: var(--ink);
    font-family: inherit;
    font-size: 30px;
    font-weight: 700;
    letter-spacing: -0.5px;
    outline: none;
  }
  .title-input::placeholder { color: var(--dim); }

  /* Minimal Inline Tags Row */
  .tags-row {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 6px;
    padding-bottom: 8px;
    border-bottom: 1px solid var(--border);
  }
  .tag-chip {
    display: inline-flex;
    align-items: center;
    gap: 5px;
    font-size: 12.5px;
    font-weight: 500;
    color: var(--lilac);
    background: rgba(223, 122, 230, 0.1);
    padding: 3px 9px;
    border-radius: 999px;
  }
  .tag-chip button {
    background: none;
    border: none;
    color: var(--lilac);
    cursor: pointer;
    font-size: 13px;
    line-height: 1;
    opacity: 0.7;
  }
  .tag-chip button:hover { opacity: 1; }
  .tag-add-input {
    background: transparent;
    border: none;
    color: var(--muted);
    font-family: inherit;
    font-size: 12.5px;
    outline: none;
    min-width: 90px;
    padding: 3px 4px;
  }
  .tag-add-input::placeholder { color: var(--dim); }

  .body-input {
    width: 100%;
    flex: 1;
    min-height: 58vh;
    background: transparent;
    border: none;
    color: #e4e4ea;
    font-family: inherit;
    font-size: 15.5px;
    line-height: 1.72;
    outline: none;
    resize: none;
  }
  .body-input::placeholder { color: var(--dim); }

  /* ===== Screenshot Paste Composer & Attachments ===== */
  .drop-overlay {
    position: fixed;
    inset: 0;
    z-index: 999;
    background: rgba(10, 10, 12, 0.86);
    border: 2px dashed var(--accent);
    display: flex;
    align-items: center;
    justify-content: center;
    pointer-events: none;
    backdrop-filter: blur(4px);
  }
  .drop-overlay-card {
    background: var(--sidebar);
    border: 1px solid var(--accent);
    border-radius: 18px;
    padding: 24px 32px;
    text-align: center;
    display: flex;
    flex-direction: column;
    gap: 6px;
  }
  .drop-overlay-title {
    font-size: 16px;
    font-weight: 700;
    color: var(--ink);
  }
  .drop-overlay-sub {
    font-size: 13px;
    color: var(--muted);
  }
  .paste-composer {
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 16px;
    padding: 12px;
    display: flex;
    align-items: center;
    gap: 12px;
    margin-bottom: 6px;
  }
  .paste-thumb {
    width: 84px;
    height: 64px;
    object-fit: cover;
    border-radius: 10px;
    background: var(--bg);
    border: 1px solid var(--border);
    flex-shrink: 0;
  }
  .paste-controls {
    flex: 1;
    min-width: 0;
    display: flex;
    flex-direction: column;
    gap: 8px;
  }
  .paste-caption {
    width: 100%;
    background: var(--bg);
    color: var(--ink);
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 8px 11px;
    font-family: inherit;
    font-size: 13px;
    outline: none;
  }
  .paste-caption:focus { border-color: var(--accent); }
  .paste-actions {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
  }
  .paste-hint {
    font-size: 11.5px;
    color: var(--muted);
  }
  .paste-btn-row {
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .btn-ghost {
    background: transparent;
    color: var(--muted);
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 6px 11px;
    font-family: inherit;
    font-size: 12.5px;
    cursor: pointer;
  }
  .btn-ghost:hover { color: var(--ink); background: var(--hover); }
  .btn-send-shot {
    background: var(--accent);
    color: #fff;
    border: none;
    border-radius: 10px;
    padding: 6px 14px;
    font-family: inherit;
    font-size: 12.5px;
    font-weight: 600;
    cursor: pointer;
  }
  .btn-send-shot:hover { opacity: 0.92; }
  .btn-send-shot:disabled { opacity: 0.5; cursor: wait; }
  .attachments-strip {
    display: flex;
    flex-direction: row;
    flex-wrap: wrap;
    align-items: flex-start;
    gap: 10px;
    margin: 4px 0 6px;
  }
  .note-attachment-img {
    max-width: 100%;
    max-height: 220px;
    object-fit: contain;
    border-radius: 12px;
    border: 1px solid var(--border);
    background: var(--sidebar);
    display: block;
    cursor: zoom-in;
  }
  .md-cols {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 14px;
    margin: 8px 0;
  }
  .md-col {
    background: var(--sidebar);
    border: 1px solid var(--border);
    border-radius: 10px;
    padding: 10px 12px;
    min-width: 0;
  }
  @media (max-width: 720px) {
    .md-cols { grid-template-columns: 1fr; }
  }
  .attachment-card {
    position: relative;
    display: inline-block;
    max-width: 100%;
    align-self: flex-start;
  }
  .attachment-actions {
    position: absolute;
    top: 8px;
    right: 8px;
    display: flex;
    gap: 6px;
    opacity: 0;
    transition: opacity 0.15s;
  }
  .attachment-card:hover .attachment-actions,
  .attachment-card:focus-within .attachment-actions {
    opacity: 1;
  }
  .att-btn {
    background: rgba(10, 10, 11, 0.82);
    backdrop-filter: blur(8px);
    color: var(--ink);
    border: 1px solid rgba(255, 255, 255, 0.16);
    border-radius: 8px;
    padding: 5px 9px;
    font-family: inherit;
    font-size: 11.5px;
    font-weight: 600;
    cursor: pointer;
  }
  .att-btn:hover { background: rgba(255, 102, 17, 0.9); border-color: transparent; color: #fff; }

  /* Fullscreen Image Lightbox */
  .lightbox-overlay {
    position: fixed;
    inset: 0;
    background: rgba(0, 0, 0, 0.88);
    backdrop-filter: blur(10px);
    z-index: 200;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    padding: 24px;
    gap: 14px;
  }
  .lightbox-img {
    max-width: 94vw;
    max-height: 82vh;
    object-fit: contain;
    border-radius: 12px;
    border: 1px solid var(--border);
  }
  .lightbox-bar {
    display: flex;
    gap: 8px;
  }

  /* Cmd+K Quick Palette */
  .cmd-overlay {
    position: fixed;
    inset: 0;
    background: rgba(0, 0, 0, 0.62);
    backdrop-filter: blur(6px);
    z-index: 180;
    display: flex;
    align-items: flex-start;
    justify-content: center;
    padding-top: 12vh;
  }
  .cmd-modal {
    width: 100%;
    max-width: 520px;
    margin: 0 16px;
    background: var(--sidebar);
    border: 1px solid var(--border);
    border-radius: 16px;
    overflow: hidden;
    box-shadow: 0 24px 60px rgba(0, 0, 0, 0.55);
  }
  .cmd-input {
    width: 100%;
    background: transparent;
    border: none;
    border-bottom: 1px solid var(--border);
    color: var(--ink);
    font-family: inherit;
    font-size: 14.5px;
    padding: 14px 16px;
    outline: none;
  }
  .cmd-list {
    max-height: 320px;
    overflow-y: auto;
    padding: 6px;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .cmd-item {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    width: 100%;
    border: none;
    background: transparent;
    color: var(--ink);
    font-family: inherit;
    font-size: 13px;
    text-align: left;
    padding: 9px 11px;
    border-radius: 10px;
    cursor: pointer;
  }
  .cmd-item:hover, .cmd-item.selected { background: var(--active); }
  .cmd-meta { font-size: 11px; color: var(--dim); flex-shrink: 0; }

  /* Slash Command Menu */
  .slash-bar {
    display: flex;
    flex-wrap: wrap;
    gap: 4px;
    padding: 6px 8px;
    background: var(--sidebar);
    border: 1px solid var(--border);
    border-radius: 10px;
    margin-bottom: 6px;
  }
  .slash-btn {
    border: none;
    background: var(--surface);
    color: var(--ink);
    font-family: inherit;
    font-size: 11.5px;
    font-weight: 600;
    padding: 4px 8px;
    border-radius: 7px;
    cursor: pointer;
  }
  .slash-btn:hover { background: var(--accent); color: #fff; }

  .mobile-only { display: none; }

  /* Compact Markdown Mode Toggle & Preview */
  .mode-toggle {
    display: inline-flex;
    background: var(--surface);
    border-radius: 999px;
    padding: 2px;
    gap: 2px;
    margin-left: 4px;
  }
  .mode-btn {
    border: none;
    background: transparent;
    color: var(--muted);
    font-family: inherit;
    font-size: 11.5px;
    font-weight: 600;
    padding: 3px 9px;
    border-radius: 999px;
    cursor: pointer;
    transition: background 0.12s, color 0.12s;
  }
  .mode-btn.active { background: var(--active); color: var(--ink); }
  .md-preview {
    font-size: 14.5px;
    line-height: 1.65;
    color: var(--ink);
    padding: 4px 0 32px;
  }
  .md-preview h1 { font-size: 22px; font-weight: 700; margin: 16px 0 6px; letter-spacing: -0.3px; }
  .md-preview h2 { font-size: 18px; font-weight: 650; margin: 14px 0 5px; letter-spacing: -0.2px; }
  .md-preview h3 { font-size: 15px; font-weight: 600; margin: 12px 0 4px; color: var(--ink); }
  .md-preview p { margin: 5px 0; }
  .md-preview ul { margin: 4px 0 6px 18px; padding: 0; }
  .md-preview li { margin: 2px 0; }
  .md-preview code {
    font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
    font-size: 12.5px;
    background: var(--surface);
    padding: 1px 5px;
    border-radius: 5px;
    color: var(--lilac);
  }
  .md-preview blockquote {
    border-left: 2.5px solid var(--accent);
    margin: 6px 0;
    padding: 2px 10px;
    color: var(--muted);
  }
  .md-preview a { color: var(--accent); text-decoration: none; }
  .md-preview a:hover { text-decoration: underline; }
  .md-check-row {
    display: flex;
    align-items: flex-start;
    gap: 8px;
    margin: 3px 0;
    cursor: pointer;
  }
  .md-check-row input { margin-top: 4px; accent-color: var(--accent); cursor: pointer; }
  .md-check-row.done span { text-decoration: line-through; color: var(--muted); }
  .md-empty { color: var(--dim); font-style: italic; font-size: 13.5px; }
  .md-live {
    min-height: 55vh;
    outline: none;
    cursor: text;
    word-break: break-word;
  }
  .md-live:empty::before {
    content: attr(data-placeholder);
    color: var(--dim);
    pointer-events: none;
  }

  /* Right-Side Headings Outline Sidebar */
  .outline-pane {
    width: 175px;
    background: var(--sidebar);
    border-left: 1px solid var(--border);
    padding: 12px 10px;
    overflow-y: auto;
    flex-shrink: 0;
    display: flex;
    flex-direction: column;
    gap: 4px;
  }
  .outline-title {
    font-size: 10px;
    font-weight: 700;
    letter-spacing: 0.6px;
    text-transform: uppercase;
    color: var(--dim);
    padding: 0 6px 4px;
  }
  .outline-item {
    border: none;
    background: transparent;
    color: var(--muted);
    font-family: inherit;
    font-size: 12px;
    text-align: left;
    padding: 4px 6px;
    border-radius: 7px;
    cursor: pointer;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
    transition: background 0.12s, color 0.12s;
  }
  .outline-item:hover { background: var(--hover); color: var(--ink); }
  .outline-item.lvl-1 { font-weight: 600; color: var(--ink); }
  .outline-item.lvl-2 { padding-left: 14px; }
  .outline-item.lvl-3 { padding-left: 22px; font-size: 11.5px; color: var(--dim); }

  @media (max-width: 1040px) {
    .outline-pane { display: none; }
  }
  @media (max-width: 860px) {
    .topbar-alias { display: none; }
    .list-pane { width: 215px; }
  }
  @media (max-width: 640px) {
    .mobile-only { display: inline-flex; }
    .list-pane { width: 100vw; }
    .editor-pane { width: 100vw; }
    .app.mobile-editing .list-pane { display: none; }
    .app:not(.mobile-editing) .editor-pane { display: none; }
  }
</style>
</head>
<body>

<div class="unlock-wrap" id="unlockCard">
  <div class="unlock-card">
    <div class="unlock-head">
      <div class="brand"><span class="dot"></span>NetNot</div>
      <span class="alias-pill">$safeAlias</span>
    </div>
    <div class="qr-pair-box">
      <div class="qr-frame" id="qrBox">
        <span class="qr-placeholder">Preparing QR...</span>
      </div>
      <p class="unlock-sub" style="text-align:center;">Scan with NetNot on your phone → Sync → &quot;Scan Web QR&quot;</p>
      <div class="status-line" id="pairStatus" style="text-align:center;"></div>
      <button class="btn-secondary" id="regenQrBtn" type="button" onclick="startWebPairSession()">Generate New QR</button>
    </div>
    <div class="manual-divider">
      <button class="manual-toggle" type="button" id="manualToggleBtn" onclick="toggleManualUnlock()">Unlock manually with 12 words ▾</button>
    </div>
    <div class="manual-section hidden" id="manualSection">
      <textarea id="phraseInput" class="phrase-input" rows="3" placeholder="12 words (manual entry)..." onkeydown="if(event.key==='Enter'){event.preventDefault();unlockVault();}"></textarea>
      <button class="btn-primary" id="unlockBtn" onclick="unlockVault()">Unlock</button>
      <div class="status-line" id="unlockStatus"></div>
    </div>
  </div>
</div>

<div class="app hidden" id="vaultArea">
  <header class="topbar">
    <div class="topbar-brand"><span class="dot ok" id="statusDot"></span>NetNot</div>

    <div class="topbar-nav">
      <button class="nav-item active" id="nav-all" onclick="setFilter('ALL', null)">
        <span>Notes</span><span class="nav-count" id="countAll">0</span>
      </button>
      <button class="nav-item" id="nav-pinned" onclick="setFilter('PINNED', null)">
        <span>Pinned</span><span class="nav-count" id="countPinned">0</span>
      </button>
      <button class="nav-item" id="nav-tasks" onclick="setFilter('TASK', null)">
        <span>Tasks</span><span class="nav-count" id="countTasks">0</span>
      </button>
    </div>

    <div class="topbar-tags" id="sidebarTags"></div>

    <div class="topbar-right">
      <button class="type-pill" style="font-size:11px;padding:3px 9px;" title="Quick Switcher (Cmd+K)" onclick="openCmdPalette()">⌘K</button>
      <span class="topbar-alias">$safeAlias</span>
      <button class="icon-btn" title="Refresh" onclick="refreshBlobs(false)">
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 12a9 9 0 1 1-2.64-6.36"/><polyline points="21 3 21 9 15 9"/></svg>
      </button>
      <button class="icon-btn" title="Lock" onclick="try{sessionStorage.removeItem(getSessionStorageKey());}catch(_){}location.reload()">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><rect x="3" y="11" width="18" height="11" rx="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/></svg>
      </button>
    </div>
  </header>

  <div class="workspace-body">
  <section class="list-pane">
    <div class="list-head">
      <input type="text" class="search-box" id="searchInput" placeholder="Search..." oninput="renderNotes()">
      <button class="btn-new" title="New Note" onclick="createNewNote()">+</button>
    </div>
    <div class="notes-scroll" id="notesList"></div>
  </section>

  <main class="editor-pane">
    <div class="editor-top">
      <div class="editor-tools">
        <button class="icon-btn mobile-only" title="Back" onclick="closeMobileEditor()">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="15 18 9 12 15 6"/></svg>
        </button>
        <button class="type-pill" id="typeToggleBtn" onclick="toggleEditorType()">Note</button>
        <button class="icon-btn" id="pinBtn" title="Pin" onclick="toggleEditorPin()">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M12 17v5"/><path d="M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z"/></svg>
        </button>
        <button class="icon-btn danger hidden" id="deleteBtn" title="Delete" onclick="deleteEditingItem()">
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><polyline points="3 6 5 6 21 6"/><path d="M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6"/><path d="M10 11v6"/><path d="M14 11v6"/></svg>
        </button>
      </div>
      <div class="save-pill">
        <span class="dot ok" id="saveDot"></span>
        <span id="autoSaveBadge">Ready</span>
      </div>
    </div>

    <div class="editor-scroll" id="editorScroll">
      <div class="editor-inner">
        <div class="paste-composer hidden" id="pasteComposer">
          <img class="paste-thumb" id="pasteThumb" alt="Preview">
          <div class="paste-controls">
            <input type="text" class="paste-caption" id="pasteCaptionInput" placeholder="Screenshot note (optional)..." onkeydown="if(event.key==='Enter'){event.preventDefault();sendPastedScreenshot();}">
            <div class="paste-actions">
              <span class="paste-hint" id="pasteMeta">Pasted · Compressed as JPEG</span>
              <div class="paste-btn-row">
                <button class="btn-ghost" type="button" onclick="cancelPastedScreenshot()">Cancel</button>
                <button class="btn-ghost hidden" type="button" id="pasteNewBtn" onclick="sendPastedScreenshot(true)">New note</button>
                <button class="btn-send-shot" type="button" id="pasteSendBtn" onclick="sendPastedScreenshot(false)">Send</button>
              </div>
            </div>
          </div>
        </div>
        <input type="text" class="title-input" id="newTitle" placeholder="Title" oninput="scheduleAutoSave()">
        <div class="tags-row" id="editorTagsRow">
          <input type="text" class="tag-add-input" id="tagAddInput" placeholder="+ Tag" onkeydown="onTagInputKey(event)">
        </div>
        <div class="attachments-strip hidden" id="editorAttachments"></div>
        <div class="slash-bar hidden" id="slashBar">
          <button type="button" class="slash-btn" onclick="applySlashBlock('# ')">H1</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock('## ')">H2</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock('### ')">H3</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock('- [ ] ')">Todo</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock('- ')">Bullet</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock('> ')">Quote</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock('`code`')">Code</button>
          <button type="button" class="slash-btn" onclick="applySlashBlock(':::cols\nLeft\n|||\nRight\n:::')">2-Col</button>
        </div>
        <textarea class="body-input hidden" id="newContent"></textarea>
        <div class="md-preview md-live" id="mdLive" contenteditable="true" data-placeholder="Start writing... (# heading, - list, [] todo, Ctrl+B/I, ⌘K to jump)" oninput="onLiveInput()" onkeydown="onLiveKeyDown(event)"></div>
      </div>
    </div>
  </main>

  <aside class="outline-pane hidden" id="outlinePane">
    <div class="outline-title">Headings</div>
    <div id="outlineList"></div>
  </aside>
  </div>
</div>

<div class="drop-overlay hidden" id="dropOverlay">
  <div class="drop-overlay-card">
    <div class="drop-overlay-title">Drop screenshot</div>
    <div class="drop-overlay-sub">Preview opens so you can add a note and send it to your phone</div>
  </div>
</div>

<div class="cmd-overlay hidden" id="cmdOverlay" onclick="if(event.target===this)closeCmdPalette()">
  <div class="cmd-modal">
    <input type="text" class="cmd-input" id="cmdInput" placeholder="Search notes, OCR text, tags or actions..." oninput="renderCmdPalette()" onkeydown="onCmdKeyDown(event)">
    <div class="cmd-list" id="cmdList"></div>
  </div>
</div>

<div class="lightbox-overlay hidden" id="lightboxOverlay" onclick="if(event.target===this)closeLightbox()">
  <img class="lightbox-img" id="lightboxImg" alt="Preview">
  <div class="lightbox-bar">
    <button type="button" class="att-btn" id="lightboxCopyBtn" onclick="copyCurrentLightboxImage()">Copy image</button>
    <button type="button" class="att-btn" onclick="downloadCurrentLightboxImage()">Download</button>
    <button type="button" class="att-btn" onclick="closeLightbox()">Close (Esc)</button>
  </div>
</div>

<script>
window.onerror = function(msg) {
  var pairEl = document.getElementById("pairStatus");
  var manualSec = document.getElementById("manualSection");
  var target = (manualSec && !manualSec.classList.contains("hidden"))
    ? document.getElementById("unlockStatus")
    : (pairEl || document.getElementById("unlockStatus"));
  if (target) { target.className = "status-line err"; target.textContent = "Error: " + msg; }
};
const EXPECTED_FP = "$safeFp".toUpperCase();
const PBKDF2_SALT = "netnot-vault-e2e-v1";
const PBKDF2_ITERATIONS = 100000;
let useSubtle = !!(window.isSecureContext && window.crypto && window.crypto.subtle && typeof window.crypto.subtle.deriveBits === "function");

let subtleKey = null;
let rawKeyBytes = null;
let lanAuthToken = "";
let decodedItems = [];
let editingItemId = null;
let editorType = "NOTE";
let editorPinned = false;
let editorTags = [];
let activeFilter = "ALL";
let activeTag = null;
let editorMode = "edit";
let autoSaveTimer = null;
let pendingPasteFile = null;
let pendingPastePreviewUrl = null;
let dragDepthCounter = 0;
let attachmentRenderSeq = 0;
let pairPollTimer = null;
let pairExpireTimer = null;
let liveSyncTimer = null;
let sseSource = null;
let sseConnected = false;
let isRefreshingBlobs = false;
let currentLightboxUrl = "";
let currentLightboxName = "";
let cmdSelectedIdx = 0;
let cmdResults = [];
let currentPairSessionId = "";
let currentPairSecretHex = "";
let lastSyncServerTime = 0;
let pwaDbPromise = null;
let isFlushingOutbox = false;
const PWA_DB_NAME = "netnot_pwa_v1";
const PWA_DB_VERSION = 1;
const PWA_BLOBS_STORE = "blobs";
const PWA_OUTBOX_STORE = "outbox";
const attachmentObjectUrlCache = new Map();
const SAFE_ATTACHMENT_RE = /^[a-zA-Z0-9._-]+$/;

function normPhrase(s) {
  return s.trim().toLowerCase().replace(/[^a-z]+/g, " ").trim();
}
function utf8Bytes(str) {
  return new TextEncoder().encode(str);
}
function bytesToUtf8(bytes) {
  return new TextDecoder().decode(bytes);
}
function b64ToBytes(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}
function b64UrlToBytes(b64u) {
  let s = b64u.replace(/-/g, "+").replace(/_/g, "/");
  while (s.length % 4 !== 0) s += "=";
  return b64ToBytes(s);
}
function bytesToB64(bytes) {
  let bin = "";
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    bin += String.fromCharCode.apply(null, bytes.subarray(i, i + chunk));
  }
  return btoa(bin);
}
function bytesToHexUpper(bytes) {
  return Array.from(bytes).map(b => b.toString(16).padStart(2, "0")).join("").toUpperCase();
}
function bytesToHexLower(bytes) {
  return Array.from(bytes).map(b => b.toString(16).padStart(2, "0")).join("");
}
async function deriveLanAuthToken(fp) {
  const cleanFp = (fp || "").trim().toUpperCase();
  if (!cleanFp || cleanFp === "LOCKED") return "";
  const inputBytes = utf8Bytes("netnot-lan-v1:" + cleanFp);
  if (useSubtle) {
    try {
      const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", inputBytes));
      return bytesToHexLower(digest).slice(0, 24);
    } catch (_) {
      useSubtle = false;
    }
  }
  return bytesToHexLower(sha256(inputBytes)).slice(0, 24);
}
function getAuthHeaders(extra) {
  const headers = Object.assign({}, extra || {});
  if (lanAuthToken) headers["X-NetNot-Token"] = lanAuthToken;
  return headers;
}
function isSafeAttachmentName(name) {
  return typeof name === "string" && name.length > 0 && name.length <= 128 &&
    name.indexOf("..") === -1 && name.indexOf("/") === -1 && name.indexOf("\\") === -1 &&
    SAFE_ATTACHMENT_RE.test(name);
}
function randBytes(n) {
  const b = new Uint8Array(n);
  if (window.crypto && window.crypto.getRandomValues) {
    window.crypto.getRandomValues(b);
  } else {
    for (let i = 0; i < n; i++) b[i] = Math.floor(Math.random() * 256);
  }
  return b;
}

/* ===== Exact Pure-JS SHA-256 + HMAC-SHA256 + PBKDF2-HMAC-SHA256 ===== */
const SHA_K = new Uint32Array([
  0x428a2f98,0x71374491,0xb5c0fbcf,0xe9b5dba5,0x3956c25b,0x59f111f1,0x923f82a4,0xab1c5ed5,
  0xd807aa98,0x12835b01,0x243185be,0x550c7dc3,0x72be5d74,0x80deb1fe,0x9bdc06a7,0xc19bf174,
  0xe49b69c1,0xefbe4786,0x0fc19dc6,0x240ca1cc,0x2de92c6f,0x4a7484aa,0x5cb0a9dc,0x76f988da,
  0x983e5152,0xa831c66d,0xb00327c8,0xbf597fc7,0xc6e00bf3,0xd5a79147,0x06ca6351,0x14292967,
  0x27b70a85,0x2e1b2138,0x4d2c6dfc,0x53380d13,0x650a7354,0x766a0abb,0x81c2c92e,0x92722c85,
  0xa2bfe8a1,0xa81a664b,0xc24b8b70,0xc76c51a3,0xd192e819,0xd6990624,0xf40e3585,0x106aa070,
  0x19a4c116,0x1e376c08,0x2748774c,0x34b0bcb5,0x391c0cb3,0x4ed8aa4a,0x5b9cca4f,0x682e6ff3,
  0x748f82ee,0x78a5636f,0x84c87814,0x8cc70208,0x90befffa,0xa4506ceb,0xbef9a3f7,0xc67178f2
]);
const SHA_W = new Uint32Array(64);
function sha256Compress(state, block, off) {
  let a = state[0], b = state[1], c = state[2], d = state[3],
      e = state[4], f = state[5], g = state[6], h = state[7];
  for (let i = 0; i < 16; i++) {
    const j = off + (i << 2);
    SHA_W[i] = ((block[j] << 24) | (block[j+1] << 16) | (block[j+2] << 8) | block[j+3]) >>> 0;
  }
  for (let i = 16; i < 64; i++) {
    const w15 = SHA_W[i - 15], w2 = SHA_W[i - 2];
    const s0 = ((w15 >>> 7) | (w15 << 25)) ^ ((w15 >>> 18) | (w15 << 14)) ^ (w15 >>> 3);
    const s1 = ((w2 >>> 17) | (w2 << 15)) ^ ((w2 >>> 19) | (w2 << 13)) ^ (w2 >>> 10);
    SHA_W[i] = (SHA_W[i - 16] + s0 + SHA_W[i - 7] + s1) >>> 0;
  }
  for (let i = 0; i < 64; i++) {
    const S1 = ((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7));
    const ch = (e & f) ^ (~e & g);
    const t1 = (h + S1 + ch + SHA_K[i] + SHA_W[i]) >>> 0;
    const S0 = ((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10));
    const maj = (a & b) ^ (a & c) ^ (b & c);
    const t2 = (S0 + maj) >>> 0;
    h = g; g = f; f = e; e = (d + t1) >>> 0;
    d = c; c = b; b = a; a = (t1 + t2) >>> 0;
  }
  state[0] = (state[0] + a) >>> 0; state[1] = (state[1] + b) >>> 0;
  state[2] = (state[2] + c) >>> 0; state[3] = (state[3] + d) >>> 0;
  state[4] = (state[4] + e) >>> 0; state[5] = (state[5] + f) >>> 0;
  state[6] = (state[6] + g) >>> 0; state[7] = (state[7] + h) >>> 0;
}
function sha256(data) {
  const st = new Uint32Array([
    0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19
  ]);
  const len = data.length;
  const paddedLen = ((len + 9 + 63) >> 6) << 6;
  const buf = new Uint8Array(paddedLen);
  buf.set(data, 0);
  buf[len] = 0x80;
  const hiBits = Math.floor(len / 0x20000000);
  const loBits = (len << 3) >>> 0;
  buf[paddedLen - 8] = (hiBits >>> 24) & 0xff; buf[paddedLen - 7] = (hiBits >>> 16) & 0xff;
  buf[paddedLen - 6] = (hiBits >>> 8) & 0xff;  buf[paddedLen - 5] = hiBits & 0xff;
  buf[paddedLen - 4] = (loBits >>> 24) & 0xff; buf[paddedLen - 3] = (loBits >>> 16) & 0xff;
  buf[paddedLen - 2] = (loBits >>> 8) & 0xff;  buf[paddedLen - 1] = loBits & 0xff;
  for (let off = 0; off < paddedLen; off += 64) sha256Compress(st, buf, off);
  const out = new Uint8Array(32);
  for (let i = 0; i < 8; i++) {
    out[i*4] = (st[i] >>> 24) & 0xff; out[i*4+1] = (st[i] >>> 16) & 0xff;
    out[i*4+2] = (st[i] >>> 8) & 0xff; out[i*4+3] = st[i] & 0xff;
  }
  return out;
}
async function pbkdf2Sha256PureJs(passBytes, saltBytes, iterations, onProgress) {
  let key = passBytes.length > 64 ? sha256(passBytes) : passBytes;
  const ipad = new Uint8Array(64), opad = new Uint8Array(64);
  for (let i = 0; i < 64; i++) {
    const kb = i < key.length ? key[i] : 0;
    ipad[i] = kb ^ 0x36; opad[i] = kb ^ 0x5c;
  }
  const initSt = [0x6a09e667,0xbb67ae85,0x3c6ef372,0xa54ff53a,0x510e527f,0x9b05688c,0x1f83d9ab,0x5be0cd19];
  const innerInit = new Uint32Array(initSt); sha256Compress(innerInit, ipad, 0);
  const outerInit = new Uint32Array(initSt); sha256Compress(outerInit, opad, 0);

  const msgBlock = new Uint8Array(64);
  msgBlock[32] = 0x80; msgBlock[62] = 0x03; msgBlock[63] = 0x00;

  const s1 = new Uint8Array(saltBytes.length + 4);
  s1.set(saltBytes, 0); s1[saltBytes.length + 3] = 1;
  const innerFull = new Uint8Array(64 + s1.length);
  innerFull.set(ipad, 0); innerFull.set(s1, 64);
  const h1 = sha256(innerFull);
  const outerFull = new Uint8Array(96);
  outerFull.set(opad, 0); outerFull.set(h1, 64);
  let u = sha256(outerFull);
  const dk = new Uint8Array(u);
  const st = new Uint32Array(8);

  const CHUNK = 2500;
  await new Promise(r => setTimeout(r, 0));
  for (let it = 1; it < iterations; it++) {
    msgBlock.set(u, 0);
    st.set(innerInit); sha256Compress(st, msgBlock, 0);
    for (let i = 0; i < 8; i++) {
      msgBlock[i*4] = (st[i] >>> 24) & 0xff; msgBlock[i*4+1] = (st[i] >>> 16) & 0xff;
      msgBlock[i*4+2] = (st[i] >>> 8) & 0xff; msgBlock[i*4+3] = st[i] & 0xff;
    }
    st.set(outerInit); sha256Compress(st, msgBlock, 0);
    for (let i = 0; i < 8; i++) {
      const v = st[i];
      u[i*4] = (v >>> 24) & 0xff; u[i*4+1] = (v >>> 16) & 0xff;
      u[i*4+2] = (v >>> 8) & 0xff; u[i*4+3] = v & 0xff;
    }
    for (let j = 0; j < 32; j++) dk[j] ^= u[j];
    if (it % CHUNK === 0) {
      if (onProgress) onProgress(Math.round((it / iterations) * 100));
      await new Promise(r => setTimeout(r, 0));
    }
  }
  return dk;
}

/* ===== Exact Pure-JS AES-256 + GCM (NIST SP 800-38D) ===== */
const AES_SBOX = new Uint8Array([
  99,124,119,123,242,107,111,197,48,1,103,43,254,215,171,118,202,130,201,125,250,89,71,240,173,212,162,175,156,164,114,192,
  183,253,147,38,54,63,247,204,52,165,229,241,113,216,49,21,4,199,35,195,24,150,5,154,7,18,128,226,235,39,178,117,
  9,131,44,26,27,110,90,160,82,59,214,179,41,227,47,132,83,209,0,237,32,252,177,91,106,203,190,57,74,76,88,207,
  208,239,170,251,67,77,51,133,69,249,2,127,80,60,159,168,81,163,64,143,146,157,56,245,188,182,218,33,16,255,243,210,
  205,12,19,236,95,151,68,23,196,167,126,61,100,93,25,115,96,129,79,220,34,42,144,136,70,238,184,20,222,94,11,219,
  224,50,58,10,73,6,36,92,194,211,172,98,145,149,228,121,231,200,55,109,141,213,78,169,108,86,244,234,101,122,174,8,
  186,120,37,46,28,166,180,198,232,221,116,31,75,189,139,138,112,62,181,102,72,3,246,14,97,53,87,185,134,193,29,158,
  225,248,152,17,105,217,142,148,155,30,135,233,206,85,40,223,140,161,137,13,191,230,66,104,65,153,45,15,176,84,187,22
]);
const AES_RCON = [0,1,2,4,8,16,32,64,128,27,54];
function aes256ExpandKey(key) {
  const rk = new Uint8Array(240);
  rk.set(key, 0);
  let bytes = 32, rconIdx = 1;
  const tmp = new Uint8Array(4);
  while (bytes < 240) {
    for (let i = 0; i < 4; i++) tmp[i] = rk[bytes - 4 + i];
    if (bytes % 32 === 0) {
      const t = tmp[0];
      tmp[0] = AES_SBOX[tmp[1]] ^ AES_RCON[rconIdx++];
      tmp[1] = AES_SBOX[tmp[2]]; tmp[2] = AES_SBOX[tmp[3]]; tmp[3] = AES_SBOX[t];
    } else if (bytes % 32 === 16) {
      for (let i = 0; i < 4; i++) tmp[i] = AES_SBOX[tmp[i]];
    }
    for (let i = 0; i < 4; i++) {
      rk[bytes] = rk[bytes - 32] ^ tmp[i];
      bytes++;
    }
  }
  return rk;
}
function xtime(a) { return ((a << 1) ^ ((a & 0x80) ? 0x1b : 0)) & 0xff; }
function aes256EncryptBlock(rk, inp) {
  const s = new Uint8Array(inp);
  for (let i = 0; i < 16; i++) s[i] ^= rk[i];
  for (let r = 1; r <= 14; r++) {
    for (let i = 0; i < 16; i++) s[i] = AES_SBOX[s[i]];
    let t = s[1]; s[1]=s[5]; s[5]=s[9]; s[9]=s[13]; s[13]=t;
    t = s[2]; s[2]=s[10]; s[10]=t; t = s[6]; s[6]=s[14]; s[14]=t;
    t = s[15]; s[15]=s[11]; s[11]=s[7]; s[7]=s[3]; s[3]=t;
    if (r < 14) {
      for (let c = 0; c < 16; c += 4) {
        const a0=s[c], a1=s[c+1], a2=s[c+2], a3=s[c+3];
        const xr = a0 ^ a1 ^ a2 ^ a3;
        s[c]   ^= xr ^ xtime(a0 ^ a1);
        s[c+1] ^= xr ^ xtime(a1 ^ a2);
        s[c+2] ^= xr ^ xtime(a2 ^ a3);
        s[c+3] ^= xr ^ xtime(a3 ^ a0);
      }
    }
    const ro = r * 16;
    for (let i = 0; i < 16; i++) s[i] ^= rk[ro + i];
  }
  return s;
}
function gf128Mul(X, Y) {
  const Z = new Uint8Array(16);
  const V = new Uint8Array(Y);
  for (let i = 0; i < 128; i++) {
    if ((X[i >> 3] & (0x80 >> (i & 7))) !== 0) {
      for (let j = 0; j < 16; j++) Z[j] ^= V[j];
    }
    const lsb = V[15] & 1;
    for (let j = 15; j > 0; j--) V[j] = ((V[j] >>> 1) | ((V[j-1] & 1) << 7)) & 0xff;
    V[0] = (V[0] >>> 1) & 0xff;
    if (lsb) V[0] ^= 0xe1;
  }
  return Z;
}
function gcmGhash(H, ciphertext) {
  let Y = new Uint8Array(16);
  const fullBlocks = Math.floor(ciphertext.length / 16);
  for (let b = 0; b < fullBlocks; b++) {
    const off = b * 16;
    for (let i = 0; i < 16; i++) Y[i] ^= ciphertext[off + i];
    Y = gf128Mul(Y, H);
  }
  const rem = ciphertext.length % 16;
  if (rem > 0) {
    const off = fullBlocks * 16;
    for (let i = 0; i < rem; i++) Y[i] ^= ciphertext[off + i];
    Y = gf128Mul(Y, H);
  }
  const bitLen = ciphertext.length * 8;
  const hi = Math.floor(bitLen / 0x100000000);
  const lo = bitLen >>> 0;
  Y[8]  ^= (hi >>> 24) & 0xff; Y[9]  ^= (hi >>> 16) & 0xff;
  Y[10] ^= (hi >>> 8) & 0xff;  Y[11] ^= hi & 0xff;
  Y[12] ^= (lo >>> 24) & 0xff; Y[13] ^= (lo >>> 16) & 0xff;
  Y[14] ^= (lo >>> 8) & 0xff;  Y[15] ^= lo & 0xff;
  return gf128Mul(Y, H);
}
function gcmCtrXor(rk, iv12, data) {
  const out = new Uint8Array(data.length);
  const ctr = new Uint8Array(16);
  ctr.set(iv12, 0);
  let counter = 2;
  for (let off = 0; off < data.length; off += 16) {
    ctr[12] = (counter >>> 24) & 0xff; ctr[13] = (counter >>> 16) & 0xff;
    ctr[14] = (counter >>> 8) & 0xff;  ctr[15] = counter & 0xff;
    counter = (counter + 1) >>> 0;
    const ks = aes256EncryptBlock(rk, ctr);
    const lim = Math.min(16, data.length - off);
    for (let i = 0; i < lim; i++) out[off + i] = data[off + i] ^ ks[i];
  }
  return out;
}
function aesGcmEncryptPureJs(keyBytes, iv12, plaintext) {
  const rk = aes256ExpandKey(keyBytes);
  const H = aes256EncryptBlock(rk, new Uint8Array(16));
  const j0 = new Uint8Array(16); j0.set(iv12, 0); j0[15] = 1;
  const s0 = aes256EncryptBlock(rk, j0);
  const ct = gcmCtrXor(rk, iv12, plaintext);
  const gh = gcmGhash(H, ct);
  const out = new Uint8Array(ct.length + 16);
  out.set(ct, 0);
  for (let i = 0; i < 16; i++) out[ct.length + i] = gh[i] ^ s0[i];
  return out;
}
function aesGcmDecryptPureJs(keyBytes, iv12, cipherWithTag) {
  if (cipherWithTag.length < 16) return null;
  const ct = cipherWithTag.subarray(0, cipherWithTag.length - 16);
  const tag = cipherWithTag.subarray(cipherWithTag.length - 16);
  const rk = aes256ExpandKey(keyBytes);
  const H = aes256EncryptBlock(rk, new Uint8Array(16));
  const j0 = new Uint8Array(16); j0.set(iv12, 0); j0[15] = 1;
  const s0 = aes256EncryptBlock(rk, j0);
  const gh = gcmGhash(H, ct);
  let diff = 0;
  for (let i = 0; i < 16; i++) diff |= ((gh[i] ^ s0[i]) ^ tag[i]);
  if (diff !== 0) return null;
  return gcmCtrXor(rk, iv12, ct);
}

/* ===== Unified Crypto Interface ===== */
async function deriveMasterKey(phrase, onProgress) {
  if (useSubtle) {
    try {
      const baseKey = await crypto.subtle.importKey("raw", utf8Bytes(phrase), "PBKDF2", false, ["deriveBits", "deriveKey"]);
      const bits = await crypto.subtle.deriveBits(
        { name: "PBKDF2", salt: utf8Bytes(PBKDF2_SALT), iterations: PBKDF2_ITERATIONS, hash: "SHA-256" },
        baseKey, 256
      );
      rawKeyBytes = new Uint8Array(bits);
      subtleKey = await crypto.subtle.importKey("raw", rawKeyBytes, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
      const fpHash = new Uint8Array(await crypto.subtle.digest("SHA-256", rawKeyBytes));
      return bytesToHexUpper(fpHash.subarray(0, 8));
    } catch (_) {
      useSubtle = false;
      subtleKey = null;
    }
  }
  rawKeyBytes = await pbkdf2Sha256PureJs(utf8Bytes(phrase), utf8Bytes(PBKDF2_SALT), PBKDF2_ITERATIONS, onProgress);
  const fpHash = sha256(rawKeyBytes);
  return bytesToHexUpper(fpHash.subarray(0, 8));
}

async function encryptJson(obj) {
  const iv = randBytes(12);
  const data = utf8Bytes(JSON.stringify(obj));
  let cipher;
  if (useSubtle && subtleKey) {
    try {
      cipher = new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv }, subtleKey, data));
    } catch (_) {
      cipher = aesGcmEncryptPureJs(rawKeyBytes, iv, data);
    }
  } else {
    cipher = aesGcmEncryptPureJs(rawKeyBytes, iv, data);
  }
  const combined = new Uint8Array(12 + cipher.length);
  combined.set(iv, 0);
  combined.set(cipher, 12);
  return bytesToB64(combined);
}

async function decryptJson(b64) {
  try {
    const combined = b64ToBytes(b64);
    if (combined.length <= 28) return null;
    const iv = combined.subarray(0, 12);
    const cipher = combined.subarray(12);
    let plainBytes;
    if (useSubtle && subtleKey) {
      try {
        plainBytes = new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv }, subtleKey, cipher));
      } catch (_) {
        plainBytes = aesGcmDecryptPureJs(rawKeyBytes, iv, cipher);
      }
    } else {
      plainBytes = aesGcmDecryptPureJs(rawKeyBytes, iv, cipher);
    }
    if (!plainBytes) return null;
    return JSON.parse(bytesToUtf8(plainBytes));
  } catch (e) {
    return null;
  }
}

async function importDirectRawKey(keyBytes) {
  rawKeyBytes = keyBytes;
  if (useSubtle) {
    try {
      subtleKey = await crypto.subtle.importKey("raw", rawKeyBytes, { name: "AES-GCM" }, false, ["encrypt", "decrypt"]);
      const fpHash = new Uint8Array(await crypto.subtle.digest("SHA-256", rawKeyBytes));
      return bytesToHexUpper(fpHash.subarray(0, 8));
    } catch (_) {
      useSubtle = false;
      subtleKey = null;
    }
  }
  const fpHash = sha256(rawKeyBytes);
  return bytesToHexUpper(fpHash.subarray(0, 8));
}

function getSessionStorageKey() {
  return "netnot_web_session_v1:" + (EXPECTED_FP || "LOCKED");
}

function persistUnlockedSession() {
  try {
    if (!rawKeyBytes || rawKeyBytes.length !== 32) return;
    sessionStorage.setItem(getSessionStorageKey(), JSON.stringify({
      keyB64: bytesToB64(rawKeyBytes),
      token: lanAuthToken || "",
      fp: EXPECTED_FP || ""
    }));
  } catch (_) {}
}

async function tryRestoreUnlockedSession() {
  try {
    const raw = sessionStorage.getItem(getSessionStorageKey());
    if (!raw) return false;
    const saved = JSON.parse(raw);
    if (!saved || !saved.keyB64) return false;
    const keyBytes = b64ToBytes(String(saved.keyB64));
    if (keyBytes.length !== 32) return false;
    const derivedFp = await importDirectRawKey(keyBytes);
    if (EXPECTED_FP && EXPECTED_FP !== "LOCKED" && derivedFp !== EXPECTED_FP) {
      sessionStorage.removeItem(getSessionStorageKey());
      return false;
    }
    if (saved.token) {
      lanAuthToken = String(saved.token);
    } else if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
      lanAuthToken = await deriveLanAuthToken(derivedFp || EXPECTED_FP);
    }
    await openUnlockedWorkspace();
    return true;
  } catch (_) {
    return false;
  }
}

function startLiveSyncPolling() {
  startSseStream();
  if (liveSyncTimer) return;
  liveSyncTimer = setInterval(() => {
    if (sseConnected) return;
    if (document.visibilityState !== "visible") return;
    if (!isVaultUnlocked() || isFlushingOutbox || isRefreshingBlobs || autoSaveTimer) return;
    refreshBlobs(true);
  }, 5000);
}

function startSseStream() {
  stopSseStream();
  if (typeof EventSource === "undefined" || !lanAuthToken) return;
  try {
    sseSource = new EventSource("/api/v1/events?token=" + encodeURIComponent(lanAuthToken));
    sseSource.onopen = () => {
      sseConnected = true;
      setSyncVisual(true, "Live");
    };
    sseSource.onmessage = () => {
      if (!isVaultUnlocked() || isFlushingOutbox || autoSaveTimer) return;
      refreshBlobs(true);
    };
    sseSource.onerror = () => {
      sseConnected = false;
    };
  } catch (_) {
    sseConnected = false;
  }
}

function stopSseStream() {
  sseConnected = false;
  if (sseSource) {
    try { sseSource.close(); } catch (_) {}
    sseSource = null;
  }
}

function stopLiveSyncPolling() {
  stopSseStream();
  if (liveSyncTimer) {
    clearInterval(liveSyncTimer);
    liveSyncTimer = null;
  }
}

async function openUnlockedWorkspace() {
  stopWebPairPolling();
  persistUnlockedSession();
  document.getElementById("unlockCard").classList.add("hidden");
  document.getElementById("vaultArea").classList.remove("hidden");
  await refreshBlobs(false);
  if (decodedItems.length > 0 && !editingItemId) {
    loadItemIntoEditor(decodedItems[0], false);
  }
  startLiveSyncPolling();
}

/* ===== Zero-Dependency Pure-JS QR Code SVG Encoder (ISO/IEC 18004, Byte, ECC-L, V1..V10) ===== */
const QR_GF_EXP = new Uint8Array(512);
const QR_GF_LOG = new Uint8Array(256);
(function initQrGf() {
  let x = 1;
  for (let i = 0; i < 255; i++) {
    QR_GF_EXP[i] = x;
    QR_GF_LOG[x] = i;
    x <<= 1;
    if (x & 0x100) x ^= 0x11d;
  }
  for (let i = 255; i < 512; i++) QR_GF_EXP[i] = QR_GF_EXP[i - 255];
})();

function qrGfMul(a, b) {
  return (a === 0 || b === 0) ? 0 : QR_GF_EXP[QR_GF_LOG[a] + QR_GF_LOG[b]];
}

function qrRsGenPoly(deg) {
  let poly = [1];
  for (let i = 0; i < deg; i++) {
    const next = new Array(poly.length + 1).fill(0);
    const root = QR_GF_EXP[i];
    for (let j = 0; j < poly.length; j++) {
      next[j] ^= poly[j];
      next[j + 1] ^= qrGfMul(poly[j], root);
    }
    poly = next;
  }
  return poly;
}

function qrRsEncode(data, ecLen) {
  const gen = qrRsGenPoly(ecLen);
  const rem = new Uint8Array(ecLen);
  for (let i = 0; i < data.length; i++) {
    const factor = data[i] ^ rem[0];
    rem.copyWithin(0, 1);
    rem[ecLen - 1] = 0;
    for (let j = 0; j < ecLen; j++) {
      rem[j] ^= qrGfMul(gen[j + 1], factor);
    }
  }
  return rem;
}

const QR_VER_L = [
  null,
  [1,  17,  7, 1,  19, 0,  0, []],
  [2,  32, 10, 1,  34, 0,  0, [6, 18]],
  [3,  53, 15, 1,  55, 0,  0, [6, 22]],
  [4,  78, 20, 1,  80, 0,  0, [6, 26]],
  [5, 106, 26, 1, 108, 0,  0, [6, 30]],
  [6, 134, 18, 2,  68, 0,  0, [6, 34]],
  [7, 154, 20, 2,  78, 0,  0, [6, 22, 38]],
  [8, 192, 24, 2,  97, 0,  0, [6, 24, 42]],
  [9, 230, 30, 2, 116, 0,  0, [6, 26, 46]],
  [10,271, 18, 2,  68, 2, 69, [6, 28, 50]]
];

function qrFormatBitsL(mask) {
  const data = (1 << 3) | mask;
  let d = data << 10;
  for (let i = 4; i >= 0; i--) {
    if (d & (1 << (i + 10))) d ^= 0x537 << i;
  }
  return ((data << 10) | d) ^ 0x5412;
}

function qrVersionBits(v) {
  let d = v << 12;
  for (let i = 5; i >= 0; i--) {
    if (d & (1 << (i + 12))) d ^= 0x1f25 << i;
  }
  return (v << 12) | d;
}

function qrEncodeBytesToMatrix(text) {
  const bytes = utf8Bytes(text);
  let spec = null;
  for (let v = 1; v < QR_VER_L.length; v++) {
    if (bytes.length <= QR_VER_L[v][1]) { spec = QR_VER_L[v]; break; }
  }
  if (!spec) throw new Error("QR data capacity exceeded: " + bytes.length + " bytes");

  const ver = spec[0], ecLen = spec[2], g1B = spec[3], g1D = spec[4], g2B = spec[5], g2D = spec[6], align = spec[7];
  const totalData = g1B * g1D + g2B * g2D;
  const size = 17 + 4 * ver;

  const bits = [];
  const pushBits = (val, n) => { for (let i = n - 1; i >= 0; i--) bits.push((val >>> i) & 1); };
  pushBits(4, 4);
  pushBits(bytes.length, ver <= 9 ? 8 : 16);
  for (let i = 0; i < bytes.length; i++) pushBits(bytes[i], 8);
  const maxBits = totalData * 8;
  for (let i = 0; i < 4 && bits.length < maxBits; i++) bits.push(0);
  while (bits.length % 8 !== 0) bits.push(0);

  const dataBytes = new Uint8Array(totalData);
  const byteCount = bits.length / 8;
  for (let i = 0; i < byteCount; i++) {
    let b = 0;
    for (let j = 0; j < 8; j++) b = (b << 1) | bits[i * 8 + j];
    dataBytes[i] = b;
  }
  const pads = [0xec, 0x11];
  for (let i = byteCount, p = 0; i < totalData; i++, p ^= 1) dataBytes[i] = pads[p];

  const blocks = [];
  let off = 0;
  for (let i = 0; i < g1B; i++) {
    const d = dataBytes.subarray(off, off + g1D); off += g1D;
    blocks.push({ d, e: qrRsEncode(d, ecLen) });
  }
  for (let i = 0; i < g2B; i++) {
    const d = dataBytes.subarray(off, off + g2D); off += g2D;
    blocks.push({ d, e: qrRsEncode(d, ecLen) });
  }
  const codewords = [];
  const maxD = Math.max(g1D, g2D);
  for (let i = 0; i < maxD; i++) {
    for (let b = 0; b < blocks.length; b++) if (i < blocks[b].d.length) codewords.push(blocks[b].d[i]);
  }
  for (let i = 0; i < ecLen; i++) {
    for (let b = 0; b < blocks.length; b++) codewords.push(blocks[b].e[i]);
  }

  const mod = [];
  const fn = [];
  for (let r = 0; r < size; r++) {
    mod.push(new Uint8Array(size));
    fn.push(new Uint8Array(size));
  }
  const setFn = (r, c, v) => { if (r >= 0 && r < size && c >= 0 && c < size) { fn[r][c] = 1; mod[r][c] = v ? 1 : 0; } };

  const drawFinder = (tr, tc) => {
    for (let dr = -1; dr <= 7; dr++) {
      for (let dc = -1; dc <= 7; dc++) {
        const r = tr + dr, c = tc + dc;
        if (r < 0 || r >= size || c < 0 || c >= size) continue;
        const inOuter = dr >= 0 && dr <= 6 && dc >= 0 && dc <= 6;
        const dark = inOuter && (
          dr === 0 || dr === 6 || dc === 0 || dc === 6 ||
          (dr >= 2 && dr <= 4 && dc >= 2 && dc <= 4)
        );
        setFn(r, c, dark ? 1 : 0);
      }
    }
  };
  drawFinder(0, 0);
  drawFinder(0, size - 7);
  drawFinder(size - 7, 0);

  for (let i = 8; i < size - 8; i++) {
    const dark = (i % 2 === 0) ? 1 : 0;
    setFn(6, i, dark);
    setFn(i, 6, dark);
  }

  for (let ai = 0; ai < align.length; ai++) {
    for (let aj = 0; aj < align.length; aj++) {
      const ar = align[ai], ac = align[aj];
      if ((ar <= 8 && ac <= 8) || (ar <= 8 && ac >= size - 8) || (ar >= size - 8 && ac <= 8)) continue;
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) {
          const dark = Math.max(Math.abs(dr), Math.abs(dc)) !== 1;
          setFn(ar + dr, ac + dc, dark ? 1 : 0);
        }
      }
    }
  }

  for (let i = 0; i <= 8; i++) {
    if (!fn[8][i]) setFn(8, i, 0);
    if (!fn[i][8]) setFn(i, 8, 0);
  }
  for (let i = size - 8; i < size; i++) {
    if (!fn[8][i]) setFn(8, i, 0);
    if (!fn[i][8]) setFn(i, 8, 0);
  }
  setFn(size - 8, 8, 1);

  if (ver >= 7) {
    const vbits = qrVersionBits(ver);
    for (let k = 0; k < 18; k++) {
      const bit = (vbits >>> k) & 1;
      const r = Math.floor(k / 3);
      const c = size - 11 + (k % 3);
      setFn(r, c, bit);
      setFn(c, r, bit);
    }
  }

  let bitIdx = 0;
  const totalBits = codewords.length * 8;
  let upward = true;
  for (let right = size - 1; right >= 1; right -= 2) {
    if (right === 6) right = 5;
    for (let step = 0; step < size; step++) {
      const r = upward ? (size - 1 - step) : step;
      for (let j = 0; j < 2; j++) {
        const c = right - j;
        if (fn[r][c]) continue;
        let bit = 0;
        if (bitIdx < totalBits) {
          bit = (codewords[bitIdx >> 3] >>> (7 - (bitIdx & 7))) & 1;
          bitIdx++;
        }
        mod[r][c] = bit;
      }
    }
    upward = !upward;
  }

  const applyMask = (src, mask) => {
    const out = src.map(row => new Uint8Array(row));
    for (let r = 0; r < size; r++) {
      for (let c = 0; c < size; c++) {
        if (fn[r][c]) continue;
        let inv = false;
        switch (mask) {
          case 0: inv = ((r + c) % 2) === 0; break;
          case 1: inv = (r % 2) === 0; break;
          case 2: inv = (c % 3) === 0; break;
          case 3: inv = ((r + c) % 3) === 0; break;
          case 4: inv = ((Math.floor(r / 2) + Math.floor(c / 3)) % 2) === 0; break;
          case 5: inv = (((r * c) % 2) + ((r * c) % 3)) === 0; break;
          case 6: inv = ((((r * c) % 2) + ((r * c) % 3)) % 2) === 0; break;
          case 7: inv = ((((r + c) % 2) + ((r * c) % 3)) % 2) === 0; break;
        }
        if (inv) out[r][c] ^= 1;
      }
    }
    const fmt = qrFormatBitsL(mask);
    for (let i = 0; i <= 5; i++) out[8][i] = (fmt >>> (14 - i)) & 1;
    out[8][7] = (fmt >>> 8) & 1;
    out[8][8] = (fmt >>> 7) & 1;
    out[7][8] = (fmt >>> 6) & 1;
    for (let i = 0; i <= 5; i++) out[5 - i][8] = (fmt >>> (5 - i)) & 1;
    for (let i = 0; i <= 6; i++) out[size - 1 - i][8] = (fmt >>> (14 - i)) & 1;
    for (let i = 0; i <= 7; i++) out[8][size - 8 + i] = (fmt >>> (7 - i)) & 1;
    return out;
  };

  const penaltyScore = (m) => {
    let score = 0;
    for (let r = 0; r < size; r++) {
      let run = 1;
      for (let c = 1; c < size; c++) {
        if (m[r][c] === m[r][c - 1]) {
          run++;
          if (run === 5) score += 3; else if (run > 5) score += 1;
        } else run = 1;
      }
    }
    for (let c = 0; c < size; c++) {
      let run = 1;
      for (let r = 1; r < size; r++) {
        if (m[r][c] === m[r - 1][c]) {
          run++;
          if (run === 5) score += 3; else if (run > 5) score += 1;
        } else run = 1;
      }
    }
    for (let r = 0; r < size - 1; r++) {
      for (let c = 0; c < size - 1; c++) {
        const v = m[r][c];
        if (v === m[r][c + 1] && v === m[r + 1][c] && v === m[r + 1][c + 1]) score += 3;
      }
    }
    const pat1 = [1,0,1,1,1,0,1,0,0,0,0];
    const pat2 = [0,0,0,0,1,0,1,1,1,0,1];
    const matchAt = (arr, start, pat) => {
      for (let k = 0; k < 11; k++) if (arr[start + k] !== pat[k]) return false;
      return true;
    };
    for (let r = 0; r < size; r++) {
      for (let c = 0; c <= size - 11; c++) {
        if (matchAt(m[r], c, pat1) || matchAt(m[r], c, pat2)) score += 40;
      }
    }
    const colArr = new Uint8Array(size);
    for (let c = 0; c < size; c++) {
      for (let r = 0; r < size; r++) colArr[r] = m[r][c];
      for (let r = 0; r <= size - 11; r++) {
        if (matchAt(colArr, r, pat1) || matchAt(colArr, r, pat2)) score += 40;
      }
    }
    let dark = 0;
    for (let r = 0; r < size; r++) for (let c = 0; c < size; c++) dark += m[r][c];
    const pct = (dark * 100) / (size * size);
    score += Math.floor(Math.abs(pct - 50) / 5) * 10;
    return score;
  };

  let bestMat = null, bestScore = Infinity;
  for (let mask = 0; mask < 8; mask++) {
    const candidate = applyMask(mod, mask);
    const s = penaltyScore(candidate);
    if (s < bestScore) { bestScore = s; bestMat = candidate; }
  }
  return { version: ver, size, matrix: bestMat };
}

function qrMatrixToSvg(qr, quiet) {
  const q = quiet || 4;
  const dim = qr.size + q * 2;
  let path = "";
  for (let r = 0; r < qr.size; r++) {
    for (let c = 0; c < qr.size; c++) {
      if (qr.matrix[r][c]) {
        path += "M" + (c + q) + "," + (r + q) + "h1v1h-1z";
      }
    }
  }
  return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + dim + ' ' + dim + '" width="216" height="216" shape-rendering="crispEdges"><rect width="' + dim + '" height="' + dim + '" fill="#ffffff"/><path d="' + path + '" fill="#000000"/></svg>';
}

/* ===== WhatsApp Web-Style Reverse QR Pairing ===== */
function stopWebPairPolling() {
  if (pairPollTimer) { clearInterval(pairPollTimer); pairPollTimer = null; }
  if (pairExpireTimer) { clearTimeout(pairExpireTimer); pairExpireTimer = null; }
}

function toggleManualUnlock() {
  const sec = document.getElementById("manualSection");
  const btn = document.getElementById("manualToggleBtn");
  if (!sec || !btn) return;
  const isHidden = sec.classList.toggle("hidden");
  btn.textContent = isHidden ? "Unlock manually with 12 words ▾" : "Unlock manually with 12 words ▴";
}

async function decryptWebPairBundle(encryptedBundle, secretHex) {
  const keyInput = utf8Bytes("netnot-wpair-v1:" + secretHex);
  const combined = b64ToBytes(encryptedBundle);
  if (combined.length <= 28) throw new Error("Invalid pairing bundle");
  const iv = combined.subarray(0, 12);
  const cipher = combined.subarray(12);
  let plainBytes = null;
  if (useSubtle) {
    try {
      const keyHash = new Uint8Array(await crypto.subtle.digest("SHA-256", keyInput));
      const aesKey = await crypto.subtle.importKey("raw", keyHash, { name: "AES-GCM" }, false, ["decrypt"]);
      plainBytes = new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv }, aesKey, cipher));
    } catch (_) {
      const keyHash = sha256(keyInput);
      plainBytes = aesGcmDecryptPureJs(keyHash, iv, cipher);
    }
  } else {
    const keyHash = sha256(keyInput);
    plainBytes = aesGcmDecryptPureJs(keyHash, iv, cipher);
  }
  if (!plainBytes) throw new Error("Could not decrypt pairing bundle");
  return JSON.parse(bytesToUtf8(plainBytes));
}

async function startWebPairSession() {
  stopWebPairPolling();
  const qrBox = document.getElementById("qrBox");
  const pairStatus = document.getElementById("pairStatus");
  const regenBtn = document.getElementById("regenQrBtn");
  if (!qrBox || !pairStatus) return;

  if (regenBtn) regenBtn.disabled = true;
  pairStatus.className = "status-line";
  pairStatus.textContent = "Starting QR session...";
  qrBox.innerHTML = '<span class="qr-placeholder">Preparing QR...</span>';

  try {
    const secretHex = bytesToHexLower(randBytes(32));
    const res = await fetch("/api/v1/web-pair/init", { method: "POST" });
    if (!res.ok) throw new Error("HTTP " + res.status);
    const initJson = await res.json();
    const sessionId = String(initJson.sessionId || "").trim().toLowerCase();
    const expiresInSec = Number(initJson.expiresInSec || 120);
    if (!sessionId) throw new Error("Could not create session");

    currentPairSessionId = sessionId;
    currentPairSecretHex = secretHex;

    const qrContent = "NNPAIR1|" + sessionId + "|" + secretHex;
    const qrMatrix = qrEncodeBytesToMatrix(qrContent);
    qrBox.innerHTML = qrMatrixToSvg(qrMatrix, 4);
    pairStatus.className = "status-line";
    pairStatus.textContent = "Waiting for scan (" + expiresInSec + "s)";
    if (regenBtn) regenBtn.disabled = false;

    const activeSessionId = sessionId;
    const activeSecretHex = secretHex;

    pairExpireTimer = setTimeout(() => {
      if (currentPairSessionId === activeSessionId) {
        stopWebPairPolling();
        pairStatus.className = "status-line err";
        pairStatus.textContent = "QR expired. Generate a new QR.";
      }
    }, expiresInSec * 1000);

    pairPollTimer = setInterval(async () => {
      if (currentPairSessionId !== activeSessionId) {
        stopWebPairPolling();
        return;
      }
      try {
        const pollRes = await fetch("/api/v1/web-pair/status?s=" + encodeURIComponent(activeSessionId), { cache: "no-store" });
        if (!pollRes.ok) return;
        const data = await pollRes.json();
        if (data.status === "EXPIRED") {
          stopWebPairPolling();
          pairStatus.className = "status-line err";
          pairStatus.textContent = "QR expired. Generate a new QR.";
          return;
        }
        if (data.status === "APPROVED" && data.encryptedBundle) {
          stopWebPairPolling();
          pairStatus.className = "status-line ok";
          pairStatus.textContent = "Approved, unlocking vault...";
          const bundle = await decryptWebPairBundle(data.encryptedBundle, activeSecretHex);
          const phrase = normPhrase(String(bundle.phrase || ""));
          if (!phrase || phrase.split(" ").filter(Boolean).length !== 12) {
            throw new Error("Invalid recovery phrase");
          }
          if (bundle.token) {
            lanAuthToken = String(bundle.token);
          }
          const derivedFp = await deriveMasterKey(phrase, pct => {
            pairStatus.textContent = "Unlocking vault (" + pct + "%)...";
          });
          const expectedFromBundle = String(bundle.fingerprint || "").trim().toUpperCase();
          if (expectedFromBundle && derivedFp !== expectedFromBundle) {
            throw new Error("Vault fingerprint mismatch");
          }
          if (EXPECTED_FP && EXPECTED_FP !== "LOCKED" && derivedFp !== EXPECTED_FP) {
            throw new Error("Vault key mismatch");
          }
          if (!lanAuthToken) {
            lanAuthToken = await deriveLanAuthToken(derivedFp || expectedFromBundle || EXPECTED_FP);
          }
          pairStatus.className = "status-line ok";
          pairStatus.textContent = "Vault unlocked";
          await openUnlockedWorkspace();
        }
      } catch (err) {
        stopWebPairPolling();
        pairStatus.className = "status-line err";
        pairStatus.textContent = "Error: " + (err && err.message ? err.message : "Pairing failed");
      }
    }, 1500);
  } catch (err) {
    if (regenBtn) regenBtn.disabled = false;
    qrBox.innerHTML = '<span class="qr-placeholder">Could not generate QR</span>';
    pairStatus.className = "status-line err";
    pairStatus.textContent = "Connection error (" + (err && err.message ? err.message : "try again") + ")";
  }
}

async function tryAutoUnlockFromHash() {
  const rawHash = (window.location.hash || "").replace(/^#/, "");
  if (!rawHash) {
    if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
      lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
    }
    return false;
  }
  const params = new URLSearchParams(rawHash);
  const keyParam = (params.get("key") || "").trim();
  const tokenParam = (params.get("token") || "").trim();
  if (tokenParam) {
    lanAuthToken = tokenParam;
  }

  // Scrub secret key/token immediately from the browser URL bar/history
  if (keyParam || tokenParam) {
    try {
      history.replaceState(null, "", window.location.pathname + window.location.search);
    } catch (_) {}
  }

  if (!keyParam) {
    if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
      lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
    }
    return false;
  }

  const statusEl = document.getElementById("unlockStatus");
  const btn = document.getElementById("unlockBtn");
  try {
    if (btn) btn.disabled = true;
    if (statusEl) {
      statusEl.className = "status-line";
      statusEl.textContent = "Verifying QR key...";
    }

    let derivedFp = "";
    if (keyParam.startsWith("v1.")) {
      const keyBytes = b64UrlToBytes(keyParam.slice(3));
      if (keyBytes.length !== 32) throw new Error("Invalid key length");
      derivedFp = await importDirectRawKey(keyBytes);
    } else {
      const phrase = normPhrase(decodeURIComponent(keyParam));
      derivedFp = await deriveMasterKey(phrase, null);
    }

    if (EXPECTED_FP && EXPECTED_FP !== "LOCKED" && derivedFp !== EXPECTED_FP) {
      if (btn) btn.disabled = false;
      if (statusEl) {
        statusEl.className = "status-line err";
        statusEl.textContent = "QR key does not match this vault.";
      }
      return false;
    }

    if (!lanAuthToken) {
      lanAuthToken = await deriveLanAuthToken(derivedFp || EXPECTED_FP);
    }

    if (statusEl) {
      statusEl.className = "status-line ok";
      statusEl.textContent = "Vault unlocked";
    }
    await openUnlockedWorkspace();
    return true;
  } catch (_) {
    if (btn) btn.disabled = false;
    if (statusEl) {
      statusEl.className = "status-line err";
      statusEl.textContent = "Could not read QR key — you can unlock with your 12 words.";
    }
    return false;
  }
}

/* ===== Notesnook-Style Workspace Logic ===== */
async function unlockVault() {
  const statusEl = document.getElementById("unlockStatus");
  const btn = document.getElementById("unlockBtn");
  statusEl.className = "status-line";
  try {
    const phrase = normPhrase(document.getElementById("phraseInput").value);
    const words = phrase.split(" ").filter(Boolean);
    if (words.length !== 12) {
      statusEl.className = "status-line err";
      statusEl.textContent = "12 words required (" + words.length + " entered).";
      return;
    }
    btn.disabled = true;
    statusEl.textContent = "Unlocking vault...";

    const derivedFp = await deriveMasterKey(phrase, pct => {
      statusEl.textContent = "Unlocking vault (" + pct + "%)...";
    });

    if (EXPECTED_FP && EXPECTED_FP !== "LOCKED" && derivedFp !== EXPECTED_FP) {
      btn.disabled = false;
      statusEl.className = "status-line err";
      statusEl.textContent = "Recovery phrase did not match.";
      return;
    }

    if (!lanAuthToken) {
      lanAuthToken = await deriveLanAuthToken(derivedFp || EXPECTED_FP);
    }

    await openUnlockedWorkspace();
  } catch (err) {
    btn.disabled = false;
    statusEl.className = "status-line err";
    statusEl.textContent = "Decryption error.";
  }
}

window.addEventListener("DOMContentLoaded", async () => {
  registerServiceWorker();
  setupPasteAndDropHandlers();
  const autoUnlocked = await tryAutoUnlockFromHash();
  if (!autoUnlocked) {
    const restored = await tryRestoreUnlockedSession();
    if (!restored) {
      startWebPairSession();
    }
  }
});

document.addEventListener("visibilitychange", () => {
  if (document.visibilityState === "visible" && isVaultUnlocked() && !isRefreshingBlobs && !autoSaveTimer) {
    refreshBlobs(true);
  }
});

window.addEventListener("online", () => {
  if (isVaultUnlocked()) {
    flushOutboxAndRefresh();
  }
});

function registerServiceWorker() {
  if ("serviceWorker" in navigator) {
    try {
      navigator.serviceWorker.register("/sw.js").catch(() => {});
    } catch (_) {}
  }
}

/* ===== Offline-First IndexedDB Cache & Outbox (netnot_pwa_v1) ===== */
function openPwaDb() {
  if (pwaDbPromise) return pwaDbPromise;
  if (typeof indexedDB === "undefined") {
    pwaDbPromise = Promise.resolve(null);
    return pwaDbPromise;
  }
  pwaDbPromise = new Promise(resolve => {
    try {
      const req = indexedDB.open(PWA_DB_NAME, PWA_DB_VERSION);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(PWA_BLOBS_STORE)) {
          db.createObjectStore(PWA_BLOBS_STORE, { keyPath: "id" });
        }
        if (!db.objectStoreNames.contains(PWA_OUTBOX_STORE)) {
          db.createObjectStore(PWA_OUTBOX_STORE, { keyPath: "id" });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    } catch (_) {
      resolve(null);
    }
  });
  return pwaDbPromise;
}

async function idbGetAll(storeName) {
  const db = await openPwaDb();
  if (!db) return [];
  return new Promise(resolve => {
    try {
      const tx = db.transaction(storeName, "readonly");
      const req = tx.objectStore(storeName).getAll();
      req.onsuccess = () => resolve(Array.isArray(req.result) ? req.result : []);
      req.onerror = () => resolve([]);
    } catch (_) {
      resolve([]);
    }
  });
}

async function idbPutMany(storeName, records) {
  if (!records || records.length === 0) return;
  const db = await openPwaDb();
  if (!db) return;
  return new Promise(resolve => {
    try {
      const tx = db.transaction(storeName, "readwrite");
      const store = tx.objectStore(storeName);
      for (const rec of records) {
        if (rec && rec.id) store.put(rec);
      }
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
      tx.onabort = () => resolve();
    } catch (_) {
      resolve();
    }
  });
}

async function idbDeleteIfNotNewer(storeName, entries) {
  if (!entries || entries.length === 0) return;
  const db = await openPwaDb();
  if (!db) return;
  return new Promise(resolve => {
    try {
      const tx = db.transaction(storeName, "readwrite");
      const store = tx.objectStore(storeName);
      for (const entry of entries) {
        const getReq = store.get(entry.id);
        getReq.onsuccess = () => {
          const cur = getReq.result;
          if (!cur || (cur.updatedAt || 0) <= (entry.updatedAt || 0)) {
            store.delete(entry.id);
          }
        };
      }
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
      tx.onabort = () => resolve();
    } catch (_) {
      resolve();
    }
  });
}

async function flushOutbox() {
  if (isFlushingOutbox) return 0;
  const pending = await idbGetAll(PWA_OUTBOX_STORE);
  if (pending.length === 0) return 0;
  isFlushingOutbox = true;
  try {
    if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
      lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
    }
    const blobs = pending.map(entry => entry.blob).filter(Boolean);
    if (blobs.length === 0) {
      await idbDeleteIfNotNewer(PWA_OUTBOX_STORE, pending);
      return 0;
    }
    const res = await fetch("/api/v1/blobs", {
      method: "POST",
      headers: getAuthHeaders({ "Content-Type": "application/json" }),
      body: JSON.stringify({ blobs })
    });
    if (!res.ok) throw new Error("HTTP " + res.status);
    await idbDeleteIfNotNewer(PWA_OUTBOX_STORE, pending);
    return blobs.length;
  } catch (_) {
    return -1;
  } finally {
    isFlushingOutbox = false;
  }
}

async function flushOutboxAndRefresh() {
  await flushOutbox();
  await refreshBlobs();
}

async function decryptBlobsToItems(blobs) {
  const items = [];
  for (const blob of (blobs || [])) {
    if (!blob || blob.isDeleted) continue;
    if (blob.spaceId && blob.spaceId !== "personal") continue;
    const item = await decryptJson(blob.encryptedPayload);
    if (!item || item.isDeleted) continue;
    items.push(item);
  }
  items.sort((a, b) => (b.isPinned ? 1 : 0) - (a.isPinned ? 1 : 0) || (b.updatedAt || 0) - (a.updatedAt || 0));
  return items;
}

function mergeBlobsByUpdatedAt(baseList, overlayList) {
  const map = new Map();
  for (const b of (baseList || [])) {
    if (b && b.id) map.set(b.id, b);
  }
  for (const b of (overlayList || [])) {
    if (!b || !b.id) continue;
    const prev = map.get(b.id);
    if (!prev || (b.updatedAt || 0) >= (prev.updatedAt || 0)) {
      map.set(b.id, b);
    }
  }
  return Array.from(map.values());
}

async function loadFromIndexedDbOffline() {
  const cachedBlobs = await idbGetAll(PWA_BLOBS_STORE);
  const outboxEntries = await idbGetAll(PWA_OUTBOX_STORE);
  const outboxBlobs = outboxEntries.map(e => e.blob).filter(Boolean);
  const merged = mergeBlobsByUpdatedAt(cachedBlobs, outboxBlobs);
  decodedItems = await decryptBlobsToItems(merged);
  renderSidebar();
  renderNotes();
  setSyncVisual(false, "Offline (cached)");
}

window.addEventListener("beforeunload", () => {
  stopWebPairPolling();
  stopLiveSyncPolling();
  if (pendingPastePreviewUrl) URL.revokeObjectURL(pendingPastePreviewUrl);
  attachmentObjectUrlCache.forEach(url => URL.revokeObjectURL(url));
  attachmentObjectUrlCache.clear();
});

function setSyncVisual(ok, text) {
  const dot = document.getElementById("statusDot");
  const saveDot = document.getElementById("saveDot");
  const badge = document.getElementById("autoSaveBadge");
  if (dot) dot.className = "dot " + (ok ? "ok" : "warn");
  if (saveDot) saveDot.className = "dot " + (ok ? "ok" : "warn");
  if (badge && text) badge.textContent = text;
}

async function refreshBlobs(isBackgroundPoll) {
  if (isRefreshingBlobs) return;
  isRefreshingBlobs = true;
  try {
    if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
      lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
    }
    await flushOutbox();
    const cachedBefore = lastSyncServerTime > 0 ? await idbGetAll(PWA_BLOBS_STORE) : [];
    const useDelta = lastSyncServerTime > 0 && cachedBefore.length > 0;
    const sinceParam = Math.max(0, lastSyncServerTime - 2000);
    const url = useDelta
      ? ("/api/v1/blobs?since=" + encodeURIComponent(String(sinceParam)))
      : "/api/v1/blobs";
    const res = await fetch(url, { headers: getAuthHeaders() });
    if (!res.ok) throw new Error("HTTP " + res.status);
    const json = await res.json();
    const incomingBlobs = Array.isArray(json.blobs) ? json.blobs : [];
    if (incomingBlobs.length > 0) {
      await idbPutMany(PWA_BLOBS_STORE, incomingBlobs);
    }
    const serverTime = Number(json.serverTime || 0);
    if (serverTime > 0) {
      lastSyncServerTime = serverTime;
    }
    const hasChanges = !isBackgroundPoll || incomingBlobs.length > 0;
    if (hasChanges) {
      const outboxEntries = await idbGetAll(PWA_OUTBOX_STORE);
      const outboxBlobs = outboxEntries.map(e => e.blob).filter(Boolean);
      const baseBlobs = useDelta ? mergeBlobsByUpdatedAt(cachedBefore, incomingBlobs) : incomingBlobs;
      const effectiveBlobs = mergeBlobsByUpdatedAt(baseBlobs, outboxBlobs);
      decodedItems = await decryptBlobsToItems(effectiveBlobs);
      renderSidebar();
      renderNotes();
      if (outboxBlobs.length > 0) {
        setSyncVisual(false, "Offline (cached)");
      } else {
        setSyncVisual(true, "Synced");
      }
    }
  } catch (_) {
    if (!isBackgroundPoll) {
      await loadFromIndexedDbOffline();
    }
  } finally {
    isRefreshingBlobs = false;
  }
}

function setFilter(filter, tag) {
  activeFilter = filter;
  activeTag = tag;
  renderSidebar();
  renderNotes();
}

function renderSidebar() {
  document.getElementById("countAll").textContent = decodedItems.length;
  document.getElementById("countPinned").textContent = decodedItems.filter(x => x.isPinned).length;
  document.getElementById("countTasks").textContent = decodedItems.filter(x => x.type === "TASK").length;

  ["all", "pinned", "tasks"].forEach(k => {
    const el = document.getElementById("nav-" + k);
    if (!el) return;
    const match = !activeTag && (
      (k === "all" && activeFilter === "ALL") ||
      (k === "pinned" && activeFilter === "PINNED") ||
      (k === "tasks" && activeFilter === "TASK")
    );
    el.classList.toggle("active", match);
  });

  const tagCounts = {};
  for (const item of decodedItems) {
    for (const t of (item.tags || [])) {
      const clean = String(t || "").trim();
      if (!clean) continue;
      tagCounts[clean] = (tagCounts[clean] || 0) + 1;
    }
  }
  const tagsBox = document.getElementById("sidebarTags");
  tagsBox.innerHTML = "";
  Object.keys(tagCounts).sort().forEach(tag => {
    const btn = document.createElement("button");
    btn.className = "nav-item tag-nav" + (activeTag === tag ? " active" : "");
    btn.onclick = () => setFilter("TAG", tag);
    const left = document.createElement("span");
    left.className = "nav-left";
    left.textContent = "#" + tag;
    const cnt = document.createElement("span");
    cnt.className = "nav-count";
    cnt.textContent = tagCounts[tag];
    btn.appendChild(left);
    btn.appendChild(cnt);
    tagsBox.appendChild(btn);
  });
}

function cleanPreviewText(raw) {
  return (raw || "")
    .replace(/!\[[^\]]*\]\([^)]*\)/g, "")
    .replace(/^#{1,3}\s+/gm, "")
    .replace(/\s+/g, " ")
    .trim();
}

function renderNotes() {
  const q = (document.getElementById("searchInput").value || "").trim().toLowerCase();
  const listEl = document.getElementById("notesList");
  listEl.innerHTML = "";

  const filtered = decodedItems.filter(it => {
    if (activeTag) {
      if (!(it.tags || []).includes(activeTag)) return false;
    } else if (activeFilter === "PINNED" && !it.isPinned) {
      return false;
    } else if (activeFilter === "TASK" && it.type !== "TASK") {
      return false;
    }
    if (q) {
      const hay = ((it.title || "") + " " + (it.content || "") + " " + (it.ocrText || "") + " " + (it.tags || []).join(" ")).toLowerCase();
      return hay.includes(q);
    }
    return true;
  });

  if (filtered.length === 0) {
    const empty = document.createElement("div");
    empty.className = "empty-list";
    empty.textContent = "No items";
    listEl.appendChild(empty);
    return;
  }

  for (const item of filtered) {
    const row = document.createElement("div");
    row.className = "note-row" + (item.id === editingItemId ? " active" : "");
    row.onclick = () => loadItemIntoEditor(item, true);

    const title = document.createElement("div");
    title.className = "note-row-title" + (item.isCompleted ? " done" : "");
    title.textContent = item.title || "Untitled";

    const previewText = cleanPreviewText(item.content);
    const preview = document.createElement("div");
    preview.className = "note-row-preview";
    preview.textContent = previewText || "Empty note";

    const meta = document.createElement("div");
    meta.className = "note-row-meta";
    const dateSpan = document.createElement("span");
    dateSpan.textContent = item.updatedAt ? new Date(item.updatedAt).toLocaleDateString("en-US", { day: "numeric", month: "short" }) : "";
    meta.appendChild(dateSpan);
    (item.tags || []).slice(0, 2).forEach(t => {
      const ts = document.createElement("span");
      ts.className = "note-row-tag";
      ts.textContent = "#" + t;
      meta.appendChild(ts);
    });

    row.appendChild(title);
    row.appendChild(preview);
    row.appendChild(meta);
    listEl.appendChild(row);
  }
}

function updateEditorControls() {
  const typeBtn = document.getElementById("typeToggleBtn");
  typeBtn.textContent = editorType === "TASK" ? "Task" : "Note";
  typeBtn.classList.toggle("task", editorType === "TASK");
  document.getElementById("pinBtn").classList.toggle("active", editorPinned);
  document.getElementById("deleteBtn").classList.toggle("hidden", !editingItemId);
  renderEditorTags();
}

function renderEditorTags() {
  const row = document.getElementById("editorTagsRow");
  const input = document.getElementById("tagAddInput");
  row.innerHTML = "";
  editorTags.forEach(tag => {
    const chip = document.createElement("span");
    chip.className = "tag-chip";
    chip.textContent = "#" + tag;
    const x = document.createElement("button");
    x.textContent = "×";
    x.onclick = () => {
      editorTags = editorTags.filter(t => t !== tag);
      renderEditorTags();
      scheduleAutoSave();
    };
    chip.appendChild(x);
    row.appendChild(chip);
  });
  row.appendChild(input);
}

function onTagInputKey(ev) {
  if (ev.key === "Enter" || ev.key === ",") {
    ev.preventDefault();
    const input = document.getElementById("tagAddInput");
    const val = input.value.trim().replace(/^#/, "");
    if (val && !editorTags.includes(val)) {
      editorTags.push(val);
      renderEditorTags();
      scheduleAutoSave();
    }
    input.value = "";
  }
}

function escapeHtml(s) {
  return String(s || "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function formatInlineMarkdown(line) {
  let out = escapeHtml(line);
  out = out.replace(/`([^`]+)`/g, "<code>$1</code>");
  out = out.replace(/\*\*([^*]+)\*\*/g, "<strong>$1</strong>");
  out = out.replace(/(^|\s)\*([^*]+)\*(?=\s|$|[.,!?;:])/g, "$1<em>$2</em>");
  out = out.replace(/\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/g, '<a href="$2" target="_blank" rel="noopener noreferrer">$1</a>');
  return out;
}

function extractHeadings(raw) {
  const lines = String(raw || "").split(/\r?\n/);
  const list = [];
  lines.forEach((line, idx) => {
    const m = line.match(/^(#{1,3})\s+(.+?)\s*$/);
    if (m) {
      list.push({ level: m[1].length, text: m[2].trim(), lineIndex: idx, id: "hd-" + list.length });
    }
  });
  return list;
}

function renderOutline(raw) {
  const pane = document.getElementById("outlinePane");
  const listEl = document.getElementById("outlineList");
  if (!pane || !listEl) return;
  const headings = extractHeadings(raw);
  if (headings.length === 0) {
    pane.classList.add("hidden");
    listEl.innerHTML = "";
    return;
  }
  pane.classList.remove("hidden");
  listEl.innerHTML = "";
  headings.forEach(h => {
    const btn = document.createElement("button");
    btn.className = "outline-item lvl-" + h.level;
    btn.textContent = h.text;
    btn.title = h.text;
    btn.onclick = () => {
      const target = document.getElementById(h.id);
      if (target) target.scrollIntoView({ behavior: "smooth", block: "start" });
    };
    listEl.appendChild(btn);
  });
}

function toggleMarkdownCheckbox(lineIdx) {
  const ta = document.getElementById("newContent");
  const lines = ta.value.split(/\r?\n/);
  if (lineIdx < 0 || lineIdx >= lines.length) return;
  if (/^-\s+\[\s\]/.test(lines[lineIdx])) {
    lines[lineIdx] = lines[lineIdx].replace(/^-\s+\[\s\]/, "- [x]");
  } else if (/^-\s+\[[xX]\]/.test(lines[lineIdx])) {
    lines[lineIdx] = lines[lineIdx].replace(/^-\s+\[[xX]\]/, "- [ ]");
  }
  ta.value = lines.join("\n");
  renderMarkdownPreview(ta.value);
  scheduleAutoSave();
}

function renderMarkdownBlockLines(lines, startLineIdx, hdCounterRef) {
  const parts = [];
  let inList = false;
  const closeList = () => {
    if (inList) { parts.push("</ul>"); inList = false; }
  };

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    const absIdx = startLineIdx + i;
    const trimmed = line.trim();
    if (/^!\[[^\]]*\]\([^)]*\)$/.test(trimmed)) {
      continue;
    }
    if (!trimmed) {
      closeList();
      continue;
    }
    const hm = line.match(/^(#{1,3})\s+(.+?)\s*$/);
    if (hm) {
      closeList();
      const lvl = hm[1].length;
      const id = "hd-" + (hdCounterRef.count++);
      parts.push("<h" + lvl + ' id="' + id + '">' + formatInlineMarkdown(hm[2]) + "</h" + lvl + ">");
      continue;
    }
    const cb = line.match(/^-\s+\[([ xX])\]\s+(.*)$/);
    if (cb) {
      closeList();
      const checked = cb[1].toLowerCase() === "x";
      parts.push(
        '<label class="md-check-row' + (checked ? " done" : "") + '">' +
        '<input type="checkbox"' + (checked ? " checked" : "") + ' onchange="toggleMarkdownCheckbox(' + absIdx + ')">' +
        "<span>" + formatInlineMarkdown(cb[2]) + "</span></label>"
      );
      continue;
    }
    const bm = line.match(/^[-*]\s+(.*)$/);
    if (bm) {
      if (!inList) { parts.push("<ul>"); inList = true; }
      parts.push("<li>" + formatInlineMarkdown(bm[1]) + "</li>");
      continue;
    }
    const bq = line.match(/^>\s?(.*)$/);
    if (bq) {
      closeList();
      parts.push("<blockquote>" + formatInlineMarkdown(bq[1]) + "</blockquote>");
      continue;
    }
    closeList();
    parts.push("<p>" + formatInlineMarkdown(line) + "</p>");
  }
  closeList();
  return parts.join("");
}

let liveImageRefs = [];

function extractImageRefsFromMarkdown(raw) {
  const refs = [];
  String(raw || "").split(/\r?\n/).forEach(line => {
    const t = line.trim();
    if (/^!\[[^\]]*\]\([^)]*\)$/.test(t)) refs.push(t);
  });
  return refs;
}

function serializeInlineNode(node) {
  if (node.nodeType === 3) return node.nodeValue || "";
  if (node.nodeType !== 1) return "";
  const tag = node.tagName.toUpperCase();
  const inner = Array.from(node.childNodes).map(serializeInlineNode).join("");
  if (tag === "STRONG" || tag === "B") return inner ? ("**" + inner + "**") : "";
  if (tag === "EM" || tag === "I") return inner ? ("*" + inner + "*") : "";
  if (tag === "CODE") return inner ? ("`" + inner + "`") : "";
  if (tag === "A") {
    const href = node.getAttribute("href") || "";
    return href ? ("[" + inner + "](" + href + ")") : inner;
  }
  if (tag === "BR") return "\n";
  return inner;
}

function serializeLiveDomToMarkdown() {
  const live = document.getElementById("mdLive");
  if (!live) return document.getElementById("newContent").value || "";
  const lines = [];
  Array.from(live.childNodes).forEach(node => {
    if (node.nodeType === 3) {
      const txt = (node.nodeValue || "").replace(/\u00a0/g, " ").trim();
      if (txt) lines.push(txt);
      return;
    }
    if (node.nodeType !== 1) return;
    const tag = node.tagName.toUpperCase();
    if (tag === "H1") lines.push("# " + serializeInlineNode(node).trim());
    else if (tag === "H2") lines.push("## " + serializeInlineNode(node).trim());
    else if (tag === "H3") lines.push("### " + serializeInlineNode(node).trim());
    else if (tag === "BLOCKQUOTE") lines.push("> " + serializeInlineNode(node).trim());
    else if (tag === "UL") {
      Array.from(node.children).forEach(li => {
        lines.push("- " + serializeInlineNode(li).trim());
      });
    } else if (node.classList && node.classList.contains("md-check-row")) {
      const cb = node.querySelector('input[type="checkbox"]');
      const sp = node.querySelector("span");
      const mark = cb && cb.checked ? "x" : " ";
      lines.push("- [" + mark + "] " + (sp ? serializeInlineNode(sp).trim() : ""));
    } else {
      const t = serializeInlineNode(node).replace(/\u00a0/g, " ");
      if (t.trim() !== "") lines.push(t);
    }
  });
  liveImageRefs.forEach(ref => lines.push(ref));
  return lines.join("\n").trim();
}

function renderLiveFromMarkdown(raw) {
  const live = document.getElementById("mdLive");
  if (!live) return;
  liveImageRefs = extractImageRefsFromMarkdown(raw);
  const textOnly = String(raw || "")
    .split(/\r?\n/)
    .filter(l => !/^!\[[^\]]*\]\([^)]*\)$/.test(l.trim()))
    .join("\n");
  const lines = textOnly.split(/\r?\n/);
  const hdRef = { count: 0 };
  const html = renderMarkdownBlockLines(lines, 0, hdRef);
  live.innerHTML = html;
}

function onLiveInput() {
  const live = document.getElementById("mdLive");
  if (!live) return;
  const sel = window.getSelection();
  if (sel && sel.rangeCount > 0 && sel.isCollapsed) {
    const node = sel.anchorNode;
    if (node && node.nodeType === 3) {
      const txt = node.nodeValue || "";
      const hm = txt.match(/^(#{1,3})\s(.+)$/);
      const bm = txt.match(/^[-*]\s(.+)$/);
      const bq = txt.match(/^>\s(.+)$/);
      if (hm) {
        const tag = "H" + hm[1].length;
        const el = document.createElement(tag);
        el.textContent = hm[2];
        const parent = node.parentNode;
        if (parent === live) live.replaceChild(el, node);
        else if (parent && parent.parentNode === live) live.replaceChild(el, parent);
        const r = document.createRange();
        r.selectNodeContents(el);
        r.collapse(false);
        sel.removeAllRanges();
        sel.addRange(r);
      } else if (bm) {
        const ul = document.createElement("ul");
        const li = document.createElement("li");
        li.textContent = bm[1];
        ul.appendChild(li);
        const parent = node.parentNode;
        if (parent === live) live.replaceChild(ul, node);
        else if (parent && parent.parentNode === live) live.replaceChild(ul, parent);
        const r = document.createRange();
        r.selectNodeContents(li);
        r.collapse(false);
        sel.removeAllRanges();
        sel.addRange(r);
      } else if (bq) {
        const el = document.createElement("blockquote");
        el.textContent = bq[1];
        const parent = node.parentNode;
        if (parent === live) live.replaceChild(el, node);
        else if (parent && parent.parentNode === live) live.replaceChild(el, parent);
        const r = document.createRange();
        r.selectNodeContents(el);
        r.collapse(false);
        sel.removeAllRanges();
        sel.addRange(r);
      }
    }
  }
  const md = serializeLiveDomToMarkdown();
  document.getElementById("newContent").value = md;
  renderOutline(md);
  scheduleAutoSave();
}

function onLiveKeyDown(ev) {
  const mod = ev.metaKey || ev.ctrlKey;
  if (mod && (ev.key === "b" || ev.key === "B")) {
    ev.preventDefault();
    document.execCommand("bold");
    onLiveInput();
  } else if (mod && (ev.key === "i" || ev.key === "I")) {
    ev.preventDefault();
    document.execCommand("italic");
    onLiveInput();
  }
}

function renderMarkdownPreview(raw) {
  renderLiveFromMarkdown(raw);
}

function setEditorMode() {
  // Always live editable preview — no separate Edit/Preview mode toggle.
}

function onContentInput() {
  const ta = document.getElementById("newContent");
  const val = ta.value;
  renderOutline(val);
  updateSlashMenuVisibility(ta);
  scheduleAutoSave();
}

function updateSlashMenuVisibility(ta) {
  const bar = document.getElementById("slashBar");
  if (!bar) return;
  const pos = ta.selectionStart || 0;
  const lineStart = ta.value.lastIndexOf("\n", pos - 1) + 1;
  const currentLine = ta.value.slice(lineStart, pos);
  bar.classList.toggle("hidden", currentLine !== "/");
}

function applySlashBlock(prefix) {
  const ta = document.getElementById("newContent");
  const pos = ta.selectionStart || 0;
  const lineStart = ta.value.lastIndexOf("\n", pos - 1) + 1;
  const before = ta.value.slice(0, lineStart);
  const after = ta.value.slice(pos);
  const hasSlash = ta.value.slice(lineStart, pos) === "/";
  const nextBefore = hasSlash ? before : ta.value.slice(0, pos);
  ta.value = nextBefore + prefix + after;
  const caret = nextBefore.length + prefix.length;
  ta.focus();
  ta.setSelectionRange(caret, caret);
  document.getElementById("slashBar").classList.add("hidden");
  onContentInput();
}

function onEditorKeyDown(ev) {
  const ta = ev.target;
  const mod = ev.metaKey || ev.ctrlKey;
  if (mod && (ev.key === "b" || ev.key === "B" || ev.key === "i" || ev.key === "I")) {
    ev.preventDefault();
    const wrap = (ev.key === "b" || ev.key === "B") ? "**" : "*";
    const s = ta.selectionStart || 0;
    const e = ta.selectionEnd || 0;
    const sel = ta.value.slice(s, e) || "text";
    ta.value = ta.value.slice(0, s) + wrap + sel + wrap + ta.value.slice(e);
    ta.setSelectionRange(s + wrap.length, s + wrap.length + sel.length);
    onContentInput();
    return;
  }
  if (ev.key === "Escape") {
    document.getElementById("slashBar").classList.add("hidden");
    return;
  }
  if (ev.key === "Enter" && !ev.shiftKey) {
    const pos = ta.selectionStart || 0;
    const lineStart = ta.value.lastIndexOf("\n", pos - 1) + 1;
    const line = ta.value.slice(lineStart, pos);
    const m = line.match(/^(\s*)(-\s+\[[ xX]\]\s+|[-*]\s+|>\s+)/);
    if (m) {
      ev.preventDefault();
      if (line.trim() === m[2].trim()) {
        ta.value = ta.value.slice(0, lineStart) + ta.value.slice(pos);
        ta.setSelectionRange(lineStart, lineStart);
      } else {
        const nextPrefix = "\n" + m[1] + (m[2].includes("[") ? "- [ ] " : m[2]);
        ta.value = ta.value.slice(0, pos) + nextPrefix + ta.value.slice(ta.selectionEnd || pos);
        const caret = pos + nextPrefix.length;
        ta.setSelectionRange(caret, caret);
      }
      onContentInput();
    }
  }
}

/* ===== Cmd+K Quick Switcher ===== */
function openCmdPalette() {
  if (!isVaultUnlocked()) return;
  const ov = document.getElementById("cmdOverlay");
  const inp = document.getElementById("cmdInput");
  ov.classList.remove("hidden");
  inp.value = "";
  cmdSelectedIdx = 0;
  renderCmdPalette();
  inp.focus();
}

function closeCmdPalette() {
  const ov = document.getElementById("cmdOverlay");
  if (ov) ov.classList.add("hidden");
}

function renderCmdPalette() {
  const q = (document.getElementById("cmdInput").value || "").trim().toLowerCase();
  const listEl = document.getElementById("cmdList");
  listEl.innerHTML = "";
  const actions = [
    { label: "New Note", meta: "Action", run: () => { createNewNote(); } },
    { label: "New Task", meta: "Action", run: () => { setFilter("TASK", null); createNewNote(); } },
    { label: "Sync Now", meta: "Action", run: () => { refreshBlobs(false); } }
  ];
  const matchedActions = actions.filter(a => !q || a.label.toLowerCase().includes(q));
  const matchedNotes = decodedItems.filter(it => {
    if (!q) return true;
    const hay = ((it.title || "") + " " + (it.content || "") + " " + (it.ocrText || "") + " " + (it.tags || []).join(" ")).toLowerCase();
    return hay.includes(q);
  }).slice(0, 12).map(it => ({
    label: it.title || "Untitled",
    meta: (it.type === "TASK" ? "Task" : "Note"),
    run: () => { loadItemIntoEditor(it, true); }
  }));
  cmdResults = matchedNotes.concat(matchedActions);
  if (cmdSelectedIdx >= cmdResults.length) cmdSelectedIdx = 0;
  cmdResults.forEach((r, idx) => {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "cmd-item" + (idx === cmdSelectedIdx ? " selected" : "");
    btn.onclick = () => { closeCmdPalette(); r.run(); };
    const left = document.createElement("span");
    left.textContent = r.label;
    const right = document.createElement("span");
    right.className = "cmd-meta";
    right.textContent = r.meta;
    btn.appendChild(left);
    btn.appendChild(right);
    listEl.appendChild(btn);
  });
}

function onCmdKeyDown(ev) {
  if (ev.key === "Escape") { ev.preventDefault(); closeCmdPalette(); return; }
  if (ev.key === "ArrowDown") {
    ev.preventDefault();
    if (cmdResults.length > 0) cmdSelectedIdx = (cmdSelectedIdx + 1) % cmdResults.length;
    renderCmdPalette();
  } else if (ev.key === "ArrowUp") {
    ev.preventDefault();
    if (cmdResults.length > 0) cmdSelectedIdx = (cmdSelectedIdx - 1 + cmdResults.length) % cmdResults.length;
    renderCmdPalette();
  } else if (ev.key === "Enter") {
    ev.preventDefault();
    const pick = cmdResults[cmdSelectedIdx];
    if (pick) { closeCmdPalette(); pick.run(); }
  }
}

document.addEventListener("keydown", ev => {
  if ((ev.metaKey || ev.ctrlKey) && (ev.key === "k" || ev.key === "K")) {
    ev.preventDefault();
    const ov = document.getElementById("cmdOverlay");
    if (ov && !ov.classList.contains("hidden")) closeCmdPalette();
    else openCmdPalette();
  } else if (ev.key === "Escape") {
    closeLightbox();
    closeCmdPalette();
  }
});

function loadItemIntoEditor(item, openMobile) {
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  editingItemId = item.id;
  editorType = item.type === "TASK" ? "TASK" : "NOTE";
  editorPinned = !!item.isPinned;
  editorTags = Array.isArray(item.tags) ? item.tags.slice() : [];
  document.getElementById("newTitle").value = item.title || "";
  document.getElementById("newContent").value = item.content || "";
  updateEditorControls();
  renderEditorAttachments(item);
  renderOutline(item.content || "");
  renderLiveFromMarkdown(item.content || "");
  renderNotes();
  setSyncVisual(true, "Saved");
  if (openMobile) document.getElementById("vaultArea").classList.add("mobile-editing");
}

function createNewNote() {
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  editingItemId = null;
  editorType = activeFilter === "TASK" ? "TASK" : "NOTE";
  editorPinned = activeFilter === "PINNED";
  editorTags = activeTag ? [activeTag] : [];
  document.getElementById("newTitle").value = "";
  document.getElementById("newContent").value = "";
  updateEditorControls();
  renderEditorAttachments(null);
  renderOutline("");
  renderLiveFromMarkdown("");
  renderNotes();
  setSyncVisual(true, "New note");
  document.getElementById("vaultArea").classList.add("mobile-editing");
  document.getElementById("newTitle").focus();
}

function closeMobileEditor() {
  document.getElementById("vaultArea").classList.remove("mobile-editing");
}

function toggleEditorType() {
  editorType = editorType === "TASK" ? "NOTE" : "TASK";
  updateEditorControls();
  scheduleAutoSave();
}

function toggleEditorPin() {
  editorPinned = !editorPinned;
  updateEditorControls();
  scheduleAutoSave();
}

function scheduleAutoSave() {
  setSyncVisual(false, "Saving...");
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  autoSaveTimer = setTimeout(() => { saveEncryptedItem(); }, 1100);
}

async function saveEncryptedItem() {
  const title = document.getElementById("newTitle").value.trim();
  const content = document.getElementById("newContent").value;
  if (!title && !content.trim()) {
    setSyncVisual(true, "Ready");
    return;
  }
  try {
    const now = Date.now();
    const existing = editingItemId ? decodedItems.find(x => x.id === editingItemId) : null;
    const id = existing ? existing.id : ((window.crypto && crypto.randomUUID) ? crypto.randomUUID() : ("web-" + now + "-" + Math.floor(Math.random()*9999)));
    editingItemId = id;
    document.getElementById("deleteBtn").classList.remove("hidden");
    const item = Object.assign({}, existing || {}, {
      id, spaceId: "personal", keyVersion: 1, type: editorType,
      title: title || "Untitled", content: content.trimEnd(),
      tags: editorTags.slice(),
      isPinned: editorPinned,
      isCompleted: existing ? !!existing.isCompleted : false,
      priority: existing ? (existing.priority || "NORMAL") : "NORMAL",
      dueDateMillis: existing ? (existing.dueDateMillis || null) : null,
      endTimeMillis: existing ? (existing.endTimeMillis || null) : null,
      calendarVisibility: existing ? (existing.calendarVisibility || "PRIVATE_ONLY") : "PRIVATE_ONLY",
      audioFileName: existing ? (existing.audioFileName || null) : null,
      audioDurationSec: existing ? (existing.audioDurationSec || 0) : 0,
      imageFileName: existing ? (existing.imageFileName || null) : null,
      aiSummary: existing ? (existing.aiSummary || null) : null,
      createdAt: existing ? (existing.createdAt || now) : now,
      updatedAt: now, isDeleted: false
    });
    const pushResult = await pushBlob(item, false);
    const idx = decodedItems.findIndex(x => x.id === id);
    if (idx >= 0) decodedItems[idx] = item; else decodedItems.unshift(item);
    decodedItems.sort((a, b) => (b.isPinned ? 1 : 0) - (a.isPinned ? 1 : 0) || (b.updatedAt || 0) - (a.updatedAt || 0));
    renderSidebar();
    renderNotes();
    if (pushResult && pushResult.queued) {
      setSyncVisual(false, "Offline (cached)");
    } else {
      setSyncVisual(true, "Saved");
    }
  } catch (_) {
    setSyncVisual(false, "Waiting for connection");
  }
}

async function deleteEditingItem() {
  if (!editingItemId) return;
  const existing = decodedItems.find(x => x.id === editingItemId);
  if (!existing) return;
  existing.isDeleted = true;
  existing.updatedAt = Date.now();
  try {
    const pushResult = await pushBlob(existing, true);
    decodedItems = decodedItems.filter(x => x.id !== existing.id);
    editingItemId = null;
    if (decodedItems.length > 0) {
      loadItemIntoEditor(decodedItems[0], false);
    } else {
      createNewNote();
    }
    renderSidebar();
    renderNotes();
    if (pushResult && pushResult.queued) {
      setSyncVisual(false, "Offline (cached)");
    } else {
      setSyncVisual(true, "Deleted");
    }
  } catch (_) {
    setSyncVisual(false, "Waiting for connection");
  }
}

async function pushBlob(item, isDeleted) {
  if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
    lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
  }
  const encryptedPayload = await encryptJson(item);
  const blob = {
    id: item.id, spaceId: "personal", keyVersion: 1,
    itemType: item.type, encryptedPayload, contentHash: "",
    updatedAt: item.updatedAt, isDeleted: !!isDeleted
  };
  await idbPutMany(PWA_BLOBS_STORE, [blob]);
  try {
    const res = await fetch("/api/v1/blobs", {
      method: "POST",
      headers: getAuthHeaders({ "Content-Type": "application/json" }),
      body: JSON.stringify({ blobs: [blob] })
    });
    if (!res.ok) throw new Error("HTTP " + res.status);
    await idbDeleteIfNotNewer(PWA_OUTBOX_STORE, [{ id: blob.id, updatedAt: blob.updatedAt }]);
    return { queued: false };
  } catch (_) {
    await idbPutMany(PWA_OUTBOX_STORE, [{ id: blob.id, blob, updatedAt: blob.updatedAt }]);
    return { queued: true };
  }
}

/* ===== Authenticated Attachment Rendering ===== */
function extractItemImageNames(item) {
  if (!item) return [];
  const names = [];
  if (item.imageFileName && isSafeAttachmentName(item.imageFileName)) {
    names.push(item.imageFileName);
  }
  const content = String(item.content || "");
  const imgRe = /!\[[^\]]*\]\(([^)]+)\)/g;
  let m;
  while ((m = imgRe.exec(content)) !== null) {
    const candidate = String(m[1] || "").trim();
    if (isSafeAttachmentName(candidate) && names.indexOf(candidate) === -1) {
      names.push(candidate);
    }
  }
  return names;
}

async function fetchAttachmentObjectUrl(fileName) {
  if (!isSafeAttachmentName(fileName)) return null;
  if (attachmentObjectUrlCache.has(fileName)) {
    return attachmentObjectUrlCache.get(fileName);
  }
  if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
    lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
  }
  const res = await fetch("/api/v1/attachments/" + encodeURIComponent(fileName), {
    headers: getAuthHeaders()
  });
  if (!res.ok) return null;
  const blob = await res.blob();
  const objUrl = URL.createObjectURL(blob);
  attachmentObjectUrlCache.set(fileName, objUrl);
  return objUrl;
}

async function copyImageUrlToClipboard(objUrl, btnEl) {
  const orig = btnEl ? btnEl.textContent : "";
  try {
    const img = new Image();
    img.crossOrigin = "anonymous";
    await new Promise((resolve, reject) => {
      img.onload = resolve;
      img.onerror = reject;
      img.src = objUrl;
    });
    const canvas = document.createElement("canvas");
    canvas.width = img.naturalWidth || img.width;
    canvas.height = img.naturalHeight || img.height;
    canvas.getContext("2d").drawImage(img, 0, 0);
    const pngBlob = await new Promise((resolve, reject) => {
      canvas.toBlob(b => b ? resolve(b) : reject(new Error("PNG failed")), "image/png");
    });
    if (navigator.clipboard && window.ClipboardItem) {
      await navigator.clipboard.write([new ClipboardItem({ "image/png": pngBlob })]);
      if (btnEl) {
        btnEl.textContent = "Copied!";
        setTimeout(() => { btnEl.textContent = orig; }, 1400);
      }
      setSyncVisual(true, "Image copied");
    } else {
      throw new Error("Clipboard unsupported");
    }
  } catch (_) {
    if (btnEl) {
      btnEl.textContent = "Failed";
      setTimeout(() => { btnEl.textContent = orig; }, 1400);
    }
  }
}

function downloadImageUrl(objUrl, fileName) {
  const a = document.createElement("a");
  a.href = objUrl;
  a.download = fileName || "netnote-image.jpg";
  document.body.appendChild(a);
  a.click();
  a.remove();
}

function openLightbox(objUrl, fileName) {
  currentLightboxUrl = objUrl;
  currentLightboxName = fileName || "netnote-image.jpg";
  document.getElementById("lightboxImg").src = objUrl;
  document.getElementById("lightboxOverlay").classList.remove("hidden");
}

function closeLightbox() {
  const ov = document.getElementById("lightboxOverlay");
  if (ov) ov.classList.add("hidden");
}

function copyCurrentLightboxImage() {
  if (!currentLightboxUrl) return;
  copyImageUrlToClipboard(currentLightboxUrl, document.getElementById("lightboxCopyBtn"));
}

function downloadCurrentLightboxImage() {
  if (!currentLightboxUrl) return;
  downloadImageUrl(currentLightboxUrl, currentLightboxName);
}

async function renderEditorAttachments(item) {
  const container = document.getElementById("editorAttachments");
  if (!container) return;
  const seq = ++attachmentRenderSeq;
  container.innerHTML = "";
  const names = extractItemImageNames(item);
  if (names.length === 0) {
    container.classList.add("hidden");
    return;
  }
  container.classList.remove("hidden");
  for (const fileName of names) {
    try {
      const objUrl = await fetchAttachmentObjectUrl(fileName);
      if (seq !== attachmentRenderSeq) return;
      if (!objUrl) continue;
      const card = document.createElement("div");
      card.className = "attachment-card";
      const img = document.createElement("img");
      img.className = "note-attachment-img";
      img.src = objUrl;
      img.alt = fileName;
      img.onclick = () => openLightbox(objUrl, fileName);
      const actions = document.createElement("div");
      actions.className = "attachment-actions";
      const copyBtn = document.createElement("button");
      copyBtn.type = "button";
      copyBtn.className = "att-btn";
      copyBtn.textContent = "Copy";
      copyBtn.onclick = ev => { ev.stopPropagation(); copyImageUrlToClipboard(objUrl, copyBtn); };
      const dlBtn = document.createElement("button");
      dlBtn.type = "button";
      dlBtn.className = "att-btn";
      dlBtn.textContent = "Save";
      dlBtn.onclick = ev => { ev.stopPropagation(); downloadImageUrl(objUrl, fileName); };
      actions.appendChild(copyBtn);
      actions.appendChild(dlBtn);
      card.appendChild(img);
      card.appendChild(actions);
      container.appendChild(card);
    } catch (_) {}
  }
  if (seq === attachmentRenderSeq && container.children.length === 0) {
    container.classList.add("hidden");
  }
}

/* ===== Cmd+V / Ctrl+V Screenshot Paste & Drag-Drop ===== */
function isVaultUnlocked() {
  const area = document.getElementById("vaultArea");
  return area && !area.classList.contains("hidden");
}

function setupPasteAndDropHandlers() {
  document.addEventListener("paste", ev => {
    if (!isVaultUnlocked()) return;
    const items = (ev.clipboardData && ev.clipboardData.items) ? ev.clipboardData.items : [];
    for (let i = 0; i < items.length; i++) {
      const it = items[i];
      if (it && it.type && it.type.indexOf("image/") === 0) {
        const file = it.getAsFile();
        if (file) {
          ev.preventDefault();
          openPastedImage(file);
          return;
        }
      }
    }
  });

  const hasFiles = ev => ev.dataTransfer && Array.from(ev.dataTransfer.types || []).indexOf("Files") !== -1;

  document.addEventListener("dragenter", ev => {
    if (!isVaultUnlocked() || !hasFiles(ev)) return;
    ev.preventDefault();
    dragDepthCounter++;
    document.getElementById("dropOverlay").classList.remove("hidden");
  });

  document.addEventListener("dragover", ev => {
    if (!isVaultUnlocked() || !hasFiles(ev)) return;
    ev.preventDefault();
  });

  document.addEventListener("dragleave", ev => {
    if (!isVaultUnlocked()) return;
    dragDepthCounter = Math.max(0, dragDepthCounter - 1);
    if (dragDepthCounter === 0) {
      document.getElementById("dropOverlay").classList.add("hidden");
    }
  });

  document.addEventListener("drop", ev => {
    if (!isVaultUnlocked()) return;
    dragDepthCounter = 0;
    document.getElementById("dropOverlay").classList.add("hidden");
    const files = (ev.dataTransfer && ev.dataTransfer.files) ? ev.dataTransfer.files : [];
    for (let i = 0; i < files.length; i++) {
      const f = files[i];
      if (f && (f.type.indexOf("image/") === 0 || /\.(png|jpe?g|webp|gif|bmp)$/i.test(f.name || ""))) {
        ev.preventDefault();
        openPastedImage(f);
        return;
      }
    }
  });
}

function openPastedImage(file) {
  if (pendingPastePreviewUrl) URL.revokeObjectURL(pendingPastePreviewUrl);
  pendingPasteFile = file;
  pendingPastePreviewUrl = URL.createObjectURL(file);
  document.getElementById("pasteThumb").src = pendingPastePreviewUrl;
  document.getElementById("pasteCaptionInput").value = "";
  const kb = Math.max(1, Math.round((file.size || 0) / 1024));
  document.getElementById("pasteMeta").textContent = "Ready (" + kb + " KB) · Compressed as JPEG";
  const sendBtn = document.getElementById("pasteSendBtn");
  const newBtn = document.getElementById("pasteNewBtn");
  const hasCurrent = !!editingItemId;
  sendBtn.disabled = false;
  sendBtn.textContent = hasCurrent ? "Add to note" : "Send";
  if (newBtn) newBtn.classList.toggle("hidden", !hasCurrent);
  document.getElementById("pasteComposer").classList.remove("hidden");
  document.getElementById("vaultArea").classList.add("mobile-editing");
  document.getElementById("pasteCaptionInput").focus();
}

function cancelPastedScreenshot() {
  pendingPasteFile = null;
  if (pendingPastePreviewUrl) {
    URL.revokeObjectURL(pendingPastePreviewUrl);
    pendingPastePreviewUrl = null;
  }
  document.getElementById("pasteComposer").classList.add("hidden");
}

function compressImageToJpegBlob(file, maxDim, quality) {
  return new Promise((resolve, reject) => {
    const tempUrl = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      try {
        URL.revokeObjectURL(tempUrl);
        let w = img.naturalWidth || img.width || 1;
        let h = img.naturalHeight || img.height || 1;
        const maxSide = Math.max(w, h);
        if (maxSide > maxDim) {
          const scale = maxDim / maxSide;
          w = Math.max(1, Math.round(w * scale));
          h = Math.max(1, Math.round(h * scale));
        }
        const canvas = document.createElement("canvas");
        canvas.width = w;
        canvas.height = h;
        const ctx = canvas.getContext("2d");
        ctx.fillStyle = "#ffffff";
        ctx.fillRect(0, 0, w, h);
        ctx.drawImage(img, 0, 0, w, h);
        canvas.toBlob(blob => {
          if (blob) resolve(blob);
          else reject(new Error("JPEG conversion failed"));
        }, "image/jpeg", quality);
      } catch (err) {
        reject(err);
      }
    };
    img.onerror = () => {
      URL.revokeObjectURL(tempUrl);
      reject(new Error("Could not read image"));
    };
    img.src = tempUrl;
  });
}

async function sendPastedScreenshot(forceNew) {
  if (!pendingPasteFile) return;
  const sendBtn = document.getElementById("pasteSendBtn");
  const newBtn = document.getElementById("pasteNewBtn");
  const metaEl = document.getElementById("pasteMeta");
  const caption = (document.getElementById("pasteCaptionInput").value || "").trim();
  sendBtn.disabled = true;
  if (newBtn) newBtn.disabled = true;
  metaEl.textContent = "Compressing...";
  setSyncVisual(false, "Uploading...");

  try {
    if (!lanAuthToken && EXPECTED_FP && EXPECTED_FP !== "LOCKED") {
      lanAuthToken = await deriveLanAuthToken(EXPECTED_FP);
    }
    const jpegBlob = await compressImageToJpegBlob(pendingPasteFile, 1600, 0.85);
    const shotId = (window.crypto && crypto.randomUUID)
      ? crypto.randomUUID().slice(0, 8)
      : (Date.now().toString(36) + Math.floor(Math.random() * 999));
    const fileName = "shot_" + shotId + ".jpg";

    metaEl.textContent = "Sending (" + Math.max(1, Math.round(jpegBlob.size / 1024)) + " KB)...";
    const uploadRes = await fetch("/api/v1/attachments/" + encodeURIComponent(fileName), {
      method: "POST",
      headers: getAuthHeaders({ "Content-Type": "image/jpeg" }),
      body: jpegBlob
    });
    if (!uploadRes.ok) throw new Error("Upload error HTTP " + uploadRes.status);

    attachmentObjectUrlCache.set(fileName, URL.createObjectURL(jpegBlob));

    const now = Date.now();
    const imgMd = caption ? (caption + "\n\n![image](" + fileName + ")") : ("![image](" + fileName + ")");
    const existing = (!forceNew && editingItemId)
      ? decodedItems.find(x => x.id === editingItemId)
      : null;

    if (existing) {
      const currentBody = (document.getElementById("newContent").value || "").trimEnd();
      const nextBody = currentBody ? (currentBody + "\n\n" + imgMd) : imgMd;
      const updated = Object.assign({}, existing, {
        title: (document.getElementById("newTitle").value || existing.title || "").trim() || existing.title,
        content: nextBody,
        imageFileName: existing.imageFileName || fileName,
        tags: editorTags.slice(),
        type: editorType,
        isPinned: editorPinned,
        updatedAt: now
      });
      const pushResult = await pushBlob(updated, true);
      const idx = decodedItems.findIndex(x => x.id === existing.id);
      if (idx >= 0) decodedItems[idx] = updated;
      cancelPastedScreenshot();
      renderSidebar();
      loadItemIntoEditor(updated, true);
      setSyncVisual(!(pushResult && pushResult.queued), (pushResult && pushResult.queued) ? "Offline (cached)" : "Added");
      if (newBtn) newBtn.disabled = false;
      return;
    }

    const id = (window.crypto && crypto.randomUUID)
      ? crypto.randomUUID()
      : ("web-" + now + "-" + Math.floor(Math.random() * 9999));
    const item = {
      id, spaceId: "personal", keyVersion: 1, type: "NOTE",
      title: caption || "Screenshot",
      content: imgMd,
      tags: activeTag ? [activeTag] : [],
      isPinned: false,
      isCompleted: false,
      priority: "NORMAL",
      dueDateMillis: null,
      endTimeMillis: null,
      calendarVisibility: "PRIVATE_ONLY",
      audioFileName: null,
      audioDurationSec: 0,
      imageFileName: fileName,
      aiSummary: null,
      createdAt: now,
      updatedAt: now,
      isDeleted: false
    };

    const pushResult = await pushBlob(item, false);
    decodedItems.unshift(item);
    decodedItems.sort((a, b) => (b.isPinned ? 1 : 0) - (a.isPinned ? 1 : 0) || (b.updatedAt || 0) - (a.updatedAt || 0));
    cancelPastedScreenshot();
    renderSidebar();
    loadItemIntoEditor(item, true);
    if (pushResult && pushResult.queued) {
      setSyncVisual(false, "Offline (cached)");
    } else {
      setSyncVisual(true, "Sent");
    }
    if (newBtn) newBtn.disabled = false;
  } catch (err) {
    sendBtn.disabled = false;
    if (newBtn) newBtn.disabled = false;
    metaEl.textContent = "Error: " + (err && err.message ? err.message : "Could not send");
    setSyncVisual(false, "Send failed");
  }
}
</script>
</body>
</html>"""
    }
}
