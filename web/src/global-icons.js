/*! @license SVG paths adapted from Lucide and Feather.
ISC License

Copyright (c) 2026 Lucide Icons and Contributors

Permission to use, copy, modify, and/or distribute this software for any
purpose with or without fee is hereby granted, provided that the above
copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES
WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF
MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR
ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES
WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN
ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF
OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

---

The following Lucide icons are derived from the Feather project:

activity, airplay, alert-circle, alert-octagon, alert-triangle, archive,
arrow-down, arrow-left, arrow-right, arrow-up, arrow-up-right, award, bar-chart-2,
bell, bold, book-open, bookmark, camera, cast, check, check-circle, chevron-down,
chevron-left, chevron-right, chevron-up, clipboard, clock, cloud, cloud-off,
code, compass, copy, database, disc, download, edit, external-link, eye, eye-off,
file-text, film, filter, flag, folder, globe, headphones, heart, help-circle,
home, image, info, italic, key, layers, link, list, lock, log-in, log-out,
mail, map-pin, menu, message-circle, message-square, mic, minus, minus-circle,
monitor, moon, more-horizontal, more-vertical, music, navigation, package,
pause, pause-circle, phone, play, play-circle, plus, plus-circle, power, radio,
refresh-cw, repeat, rotate-ccw, rss, save, search, send, server, settings,
share, shield, shuffle, skip-back, skip-forward, slash, sliders, smartphone,
star, sun, tag, terminal, thumbs-up, trash, trash-2, trending-up, tv, type,
unlock, upload, user, user-plus, users, video, volume-1, volume-2, volume-x, x
x-circle, zap

The MIT License (MIT) (for the icons listed above)

Copyright (c) 2013-present Cole Bemis

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
*/
// 全站统一 Lucide / Feather 矢量图标库与自动水合器

import { PLAYER_ICONS } from './player-icons.js';

const svg = inner =>
  `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${inner}</svg>`;

const svgFill = inner =>
  `<svg viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${inner}</svg>`;

const EXTRA_SVGS = {
  // ── 导航与方向 ──
  home: svg('<path d="M15 21v-8a1 1 0 0 0-1-1h-4a1 1 0 0 0-1 1v8"/><path d="M3 10a2 2 0 0 1 .709-1.528l7-5.999a2 2 0 0 1 2.582 0l7 5.999A2 2 0 0 1 21 10v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"/>'),
  search: svg('<circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/>'),
  searchOff: svg('<path d="m13.5 8.5-5 5"/><path d="m8.5 8.5 5 5"/><circle cx="11" cy="11" r="8"/><path d="m21 21-4.3-4.3"/>'),
  explore: svg('<circle cx="12" cy="12" r="10"/><polygon points="16.24 7.76 14.12 14.12 7.76 16.24 9.88 9.88 16.24 7.76"/>'),
  arrowBack: svg('<path d="m12 19-7-7 7-7"/><path d="M19 12H5"/>'),
  arrowUpward: svg('<path d="m5 12 7-7 7 7"/><path d="M12 19V5"/>'),
  arrowDownward: svg('<path d="M12 5v14"/><path d="m19 12-7 7-7-7"/>'),
  arrowOutward: svg('<path d="M7 7h10v10"/><path d="M7 17 17 7"/>'),
  chevronLeft: svg('<path d="m15 18-6-6 6-6"/>'),
  openInNew: svg('<path d="M15 3h6v6"/><path d="M10 14 21 3"/><path d="M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6"/>'),
  sort: svg('<path d="m3 16 4 4 4-4"/><path d="M7 20V4"/><path d="m21 8-4-4-4 4"/><path d="M17 4v16"/>'),
  refresh: svg('<path d="M3 12a9 9 0 0 1 9-9 9.75 9.75 0 0 1 6.74 2.74L21 8"/><path d="M21 3v5h-5"/><path d="M21 12a9 9 0 0 1-9 9 9.75 9.75 0 0 1-6.74-2.74L3 16"/><path d="M8 16H3v5"/>'),
  restore: svg('<path d="M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8"/><path d="M3 3v5h5"/>'),
  menu: svg('<line x1="4" x2="20" y1="12" y2="12"/><line x1="4" x2="20" y1="6" y2="6"/><line x1="4" x2="20" y1="18" y2="18"/>'),

  // ── 用户与社区 ──
  person: svg('<path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>'),
  personAdd: svg('<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><line x1="19" x2="19" y1="8" y2="14"/><line x1="22" x2="16" y1="11" y2="11"/>'),
  users: svg('<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M22 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>'),
  badge: svg('<rect width="18" height="14" x="3" y="5" rx="2"/><circle cx="9" cy="12" r="2"/><path d="M14 10h4"/><path d="M14 14h3"/>'),
  manageAccounts: svg('<path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><circle cx="19" cy="11" r="2.2"/><path d="M19 7.8v1"/><path d="M19 13.2v1"/><path d="m21.8 9.4-.9.5"/><path d="m17.1 12.1-.9.5"/><path d="m21.8 12.6-.9-.5"/><path d="m17.1 9.9-.9-.5"/>'),
  shieldCheck: svg('<path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"/><path d="m9 12 2 2 4-4"/>'),
  shield: svg('<path d="M20 13c0 5-3.5 7.5-7.66 8.95a1 1 0 0 1-.67-.01C7.5 20.5 4 18 4 13V6a1 1 0 0 1 1-1c2 0 4.5-1.2 6.24-2.72a1.17 1.17 0 0 1 1.52 0C14.51 3.81 17 5 19 5a1 1 0 0 1 1 1z"/>'),
  lock: svg('<rect width="18" height="11" x="3" y="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 10 0v4"/>'),
  lockOpen: svg('<rect width="18" height="11" x="3" y="11" rx="2" ry="2"/><path d="M7 11V7a5 5 0 0 1 9.9-1"/>'),
  key: svg('<circle cx="7.5" cy="15.5" r="5.5"/><path d="m21 2-9.6 9.6"/><path d="m15.5 7.5 3 3L22 7l-2-2"/>'),
  password: svg('<rect width="20" height="12" x="2" y="6" rx="2"/><path d="M12 10v4"/><path d="m10.3 11 3.4 2"/><path d="m13.7 11-3.4 2"/><path d="M6.5 10v4"/><path d="m4.8 11 3.4 2"/><path d="m8.2 11-3.4 2"/><path d="M17.5 10v4"/><path d="m15.8 11 3.4 2"/><path d="m19.2 11-3.4 2"/>'),
  fingerprint: svg('<path d="M12 10a2 2 0 0 0-2 2c0 1.02-.1 2.51-.26 4"/><path d="M14 13.12c0 2.38 0 6.38-1 8.88"/><path d="M17.29 21.02c.12-.6.43-2.3.5-3.02"/><path d="M2 12a10 10 0 0 1 18-6"/><path d="M2 16h.01"/><path d="M21.8 16c.2-2 .131-5.354 0-6"/><path d="M5 19.5C5.5 18 6 15 6 12a6 6 0 0 1 .34-2"/><path d="M8.65 22c.21-.66.45-1.32.57-2"/><path d="M9 6.8a6 6 0 0 1 9 5.2v2"/>'),
  login: svg('<path d="M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4"/><polyline points="10 17 15 12 10 7"/><line x1="15" x2="3" y1="12" y2="12"/>'),
  logout: svg('<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" x2="9" y1="12" y2="12"/>'),
  block: svg('<circle cx="12" cy="12" r="10"/><path d="m4.9 4.9 14.2 14.2"/>'),
  flag: svg('<path d="M4 15s1-1 4-1 5 2 8 2 4-1 4-1V3s-1 1-4 1-5-2-8-2-4 1-4 1z"/><line x1="4" x2="4" y1="22" y2="15"/>'),
  gavel: svg('<path d="m14.5 12.5-8 8a2.119 2.119 0 1 1-3-3l8-8"/><path d="m16 16 6-6"/><path d="m8 8 6-6"/><path d="m9 7 8 8"/><path d="m21 11-8-8"/>'),
  award: svg('<circle cx="12" cy="8" r="6"/><path d="M15.477 12.89 17 22l-5-3-5 3 1.523-9.11"/>'),
  crown: svg('<path d="M11.562 3.266a.5.5 0 0 1 .876 0L15.39 8.87a1 1 0 0 0 1.516.294L21.183 5.5a.5.5 0 0 1 .798.519l-2.834 10.246a1 1 0 0 1-.956.734H5.81a1 1 0 0 1-.957-.734L2.02 6.02a.5.5 0 0 1 .798-.519l4.276 3.664a1 1 0 0 0 1.516-.294z"/><path d="M5 21h14"/>'),
  heartHandshake: svg('<path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/><path d="M12 5 9.04 7.96a2.17 2.17 0 0 0 0 3.08c.82.82 2.13.85 3 .07l2.07-1.9a2.82 2.82 0 0 1 3.79 0l2.96 2.66"/>'),
  campaign: svg('<path d="m3 11 18-5v12L3 14v-3z"/><path d="M11.6 16.8a3 3 0 1 1-5.8-1.6"/>'),
  mail: svg('<rect width="20" height="16" x="2" y="4" rx="2"/><path d="m22 7-8.97 5.7a1.94 1.94 0 0 1-2.06 0L2 7"/>'),
  helpCircle: svg('<circle cx="12" cy="12" r="10"/><path d="M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3"/><path d="M12 17h.01"/>'),
  mapPin: svg('<path d="M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0"/><circle cx="12" cy="10" r="3"/>'),
  messageSquare: svg('<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>'),

  // ── 音乐、音频与媒体 ──
  disc: svg('<circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="3"/>'),
  radio: svg('<path d="M4.9 19.1C1 15.2 1 8.8 4.9 4.9"/><path d="M7.8 16.2c-2.3-2.3-2.3-6.1 0-8.5"/><circle cx="12" cy="12" r="2"/><path d="M16.2 7.8c2.3 2.3 2.3 6.1 0 8.5"/><path d="M19.1 4.9C23 8.8 23 15.1 19.1 19"/>'),
  podcast: svg('<path d="M16.85 18.58a9 9 0 1 0-9.7 0"/><path d="M8 14a5 5 0 1 1 8 0"/><circle cx="12" cy="11" r="1"/><path d="M13 17a1 1 0 1 0-2 0l.5 4.5a.5.5 0 1 0 1 0Z"/>'),
  headphones: svg('<path d="M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3"/>'),
  mic: svg('<path d="M12 2a3 3 0 0 0-3 3v7a3 3 0 0 0 6 0V5a3 3 0 0 0-3-3Z"/><path d="M19 10v2a7 7 0 0 1-14 0v-2"/><line x1="12" x2="12" y1="19" y2="22"/>'),
  videocam: svg('<path d="m16 13 5.223 3.482a.5.5 0 0 0 .777-.416V7.87a.5.5 0 0 0-.752-.432L16 10.5"/><rect x="2" y="6" width="14" height="12" rx="2"/>'),
  tv: svg('<rect width="20" height="15" x="2" y="7" rx="2" ry="2"/><polyline points="17 2 12 7 7 2"/>'),
  volumeDown: svg('<path d="M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z"/><path d="M16 9a5 5 0 0 1 0 6"/>'),
  volumeOff: svg('<path d="M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z"/><line x1="22" x2="16" y1="9" y2="15"/><line x1="16" x2="22" y1="9" y2="15"/>'),
  volumeMute: svg('<path d="M11 4.702a.705.705 0 0 0-1.203-.498L6.413 7.587A1.4 1.4 0 0 1 5.416 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.416a1.4 1.4 0 0 1 .997.413l3.383 3.384A.705.705 0 0 0 11 19.298z"/>'),
  heartCrack: svg('<path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/><path d="m12 13-1-1 2-2-3-3 2-2"/>'),
  thumbUpFilled: svgFill('<path d="M7 10v12"/><path d="M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88Z"/>'),
  hq: svg('<rect width="20" height="14" x="2" y="5" rx="2"/><path d="M6 9v6M10 9v6M6 12h4"/><circle cx="15.5" cy="12" r="2.2"/><path d="m16.8 13.3 1.4 1.4"/>'),
  spatialOff: svg('<path d="M12 12a3 3 0 1 0 3 3"/><path d="m2 2 20 20"/><path d="M7.5 13.5c-1.1 1-1.5 2.5-1.5 4.5h12c0-1-.2-2-.6-2.9"/><circle cx="12" cy="7" r="3"/>'),

  // ── 操作与表单 ──
  plus: svg('<path d="M5 12h14"/><path d="M12 5v14"/>'),
  plusCircle: svg('<circle cx="12" cy="12" r="10"/><path d="M8 12h8"/><path d="M12 8v8"/>'),
  minus: svg('<path d="M5 12h14"/>'),
  minusCircle: svg('<circle cx="12" cy="12" r="10"/><path d="M8 12h8"/>'),
  checkCircle: svg('<circle cx="12" cy="12" r="10"/><path d="m9 12 2 2 4-4"/>'),
  radioOn: svg('<circle cx="12" cy="12" r="10"/><circle cx="12" cy="12" r="4" fill="currentColor"/>'),
  radioOff: svg('<circle cx="12" cy="12" r="10"/>'),
  trash: svg('<path d="M3 6h18"/><path d="M19 6v14c0 1-1 2-2 2H7c-1 0-2-1-2-2V6"/><path d="M8 6V4c0-1 1-2 2-2h4c1 0 2 1 2 2v2"/><line x1="10" x2="10" y1="11" y2="17"/><line x1="14" x2="14" y1="11" y2="17"/>'),
  save: svg('<path d="M15.2 3a2 2 0 0 1 1.4.6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z"/><path d="M17 21v-7a1 1 0 0 0-1-1H8a1 1 0 0 0-1 1v7"/><path d="M7 3v4a1 1 0 0 0 1 1h7"/>'),
  copy: svg('<rect width="14" height="14" x="8" y="8" rx="2" ry="2"/><path d="M4 16c-1.1 0-2-.9-2-2V4c0-1.1.9-2 2-2h10c1.1 0 2 .9 2 2"/>'),
  link: svg('<path d="M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71"/><path d="M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71"/>'),
  pin: svg('<path d="M12 17v5"/><path d="M9 10.76a2 2 0 0 1-1.11 1.79l-1.78.9A2 2 0 0 0 5 15.24V16a1 1 0 0 0 1 1h12a1 1 0 0 0 1-1v-.76a2 2 0 0 0-1.11-1.79l-1.78-.9A2 2 0 0 1 15 10.76V7a1 1 0 0 1 1-1 2 2 0 0 0 0-4H8a2 2 0 0 0 0 4 1 1 0 0 1 1 1z"/>'),
  tag: svg('<path d="M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z"/><circle cx="7.5" cy="7.5" r=".5" fill="currentColor"/>'),
  archive: svg('<rect width="20" height="5" x="2" y="3" rx="1"/><path d="M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8"/><path d="M10 12h4"/>'),
  unarchive: svg('<rect width="20" height="5" x="2" y="3" rx="1"/><path d="M4 8v11a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8"/><path d="m9.5 14.5 2.5-2.5 2.5 2.5"/><path d="M12 12v6"/>'),
  camera: svg('<path d="M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3l-2.5-3z"/><circle cx="12" cy="13" r="3"/>'),
  qrCode: svg('<rect width="5" height="5" x="3" y="3" rx="1"/><rect width="5" height="5" x="16" y="3" rx="1"/><rect width="5" height="5" x="3" y="16" rx="1"/><path d="M21 16h-3a2 2 0 0 0-2 2v3"/><path d="M21 21v.01"/><path d="M12 7v3a2 2 0 0 1-2 2H7"/><path d="M3 12h.01"/><path d="M12 3h.01"/><path d="M12 16v.01"/><path d="M16 12h1"/><path d="M21 12v.01"/><path d="M12 21v-1"/>'),
  eye: svg('<path d="M2.062 12.348a1 1 0 0 1 0-.696 10.75 10.75 0 0 1 19.876 0 1 1 0 0 1 0 .696 10.75 10.75 0 0 1-19.876 0"/><circle cx="12" cy="12" r="3"/>'),
  eyeOff: svg('<path d="M10.733 5.076a10.744 10.744 0 0 1 11.205 6.575 1 1 0 0 1 0 .696 10.747 10.747 0 0 1-1.444 2.49"/><path d="M14.084 14.158a3 3 0 0 1-4.242-4.242"/><path d="M17.479 17.499a10.75 10.75 0 0 1-15.417-5.151 1 1 0 0 1 0-.696 10.75 10.75 0 0 1 4.446-5.143"/><path d="m2 2 20 20"/>'),
  send: svg('<path d="M14.536 21.686a.5.5 0 0 0 .937-.024l6.5-19a.496.496 0 0 0-.635-.635l-19 6.5a.5.5 0 0 0-.024.937l7.93 3.18a2 2 0 0 1 1.112 1.11z"/><path d="m21.854 2.147-10.94 10.939"/>'),
  upload: svg('<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" x2="12" y1="3" y2="15"/>'),
  quote: svg('<path d="M16 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z"/><path d="M5 3a2 2 0 0 0-2 2v6a2 2 0 0 0 2 2 1 1 0 0 1 1 1v1a2 2 0 0 1-2 2 1 1 0 0 0-1 1v2a1 1 0 0 0 1 1 6 6 0 0 0 6-6V5a2 2 0 0 0-2-2z"/>'),

  // ── 编辑器 / 排版 ──
  heading: svg('<path d="M6 12h12"/><path d="M6 20V4"/><path d="M18 20V4"/>'),
  bold: svg('<path d="M6 12h9a4 4 0 0 1 0 8H7a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1h7a4 4 0 0 1 0 8"/>'),
  italic: svg('<line x1="19" x2="10" y1="4" y2="4"/><line x1="14" x2="5" y1="20" y2="20"/><line x1="15" x2="9" y1="4" y2="20"/>'),
  code: svg('<polyline points="16 18 22 12 16 6"/><polyline points="8 6 2 12 8 18"/>'),
  listBullet: svg('<path d="M3 12h.01"/><path d="M3 18h.01"/><path d="M3 6h.01"/><path d="M8 12h13"/><path d="M8 18h13"/><path d="M8 6h13"/>'),
  listOrdered: svg('<path d="M10 12h11"/><path d="M10 18h11"/><path d="M10 6h11"/><path d="M4 10h2"/><path d="M4 6h1v4"/><path d="M6 18H4c0-1 2-2 2-3s-1-1.5-2-1"/>'),
  textSize: svg('<polyline points="4 7 4 4 20 4 20 7"/><line x1="9" x2="15" y1="20" y2="20"/><line x1="12" x2="12" y1="4" y2="20"/>'),
  minusRule: svg('<path d="M3 12h18"/>'),

  // ── 系统、网络、统计与状态 ──
  settings: svg('<path d="M12.22 2h-.44a2 2 0 0 0-2 2v.18a2 2 0 0 1-1 1.73l-.43.25a2 2 0 0 1-2 0l-.15-.08a2 2 0 0 0-2.73.73l-.22.38a2 2 0 0 0 .73 2.73l.15.1a2 2 0 0 1 1 1.72v.51a2 2 0 0 1-1 1.74l-.15.09a2 2 0 0 0-.73 2.73l.22.38a2 2 0 0 0 2.73.73l.15-.08a2 2 0 0 1 2 0l.43.25a2 2 0 0 1 1 1.73V20a2 2 0 0 0 2 2h.44a2 2 0 0 0 2-2v-.18a2 2 0 0 1 1-1.73l.43-.25a2 2 0 0 1 2 0l.15.08a2 2 0 0 0 2.73-.73l.22-.39a2 2 0 0 0-.73-2.73l-.15-.08a2 2 0 0 1-1-1.74v-.5a2 2 0 0 1 1-1.74l.15-.09a2 2 0 0 0 .73-2.73l-.22-.38a2 2 0 0 0-2.73-.73l-.15.08a2 2 0 0 1-2 0l-.43-.25a2 2 0 0 1-1-1.73V4a2 2 0 0 0-2-2z"/><circle cx="12" cy="12" r="3"/>'),
  palette: svg('<circle cx="13.5" cy="6.5" r=".5" fill="currentColor"/><circle cx="17.5" cy="10.5" r=".5" fill="currentColor"/><circle cx="8.5" cy="7.5" r=".5" fill="currentColor"/><circle cx="6.5" cy="12.5" r=".5" fill="currentColor"/><path d="M12 2C6.5 2 2 6.5 2 12s4.5 10 10 10c.926 0 1.648-.746 1.648-1.688 0-.437-.18-.835-.437-1.125-.29-.289-.438-.652-.438-1.125a1.64 1.64 0 0 1 1.668-1.668h1.996c3.051 0 5.555-2.503 5.555-5.554C21.965 6.012 17.461 2 12 2z"/>'),
  droplet: svg('<path d="M12 22a7 7 0 0 0 7-7c0-2-1-3.9-3-5.5s-3.5-4-4-6.5c-.5 2.5-2 4.9-4 6.5C6 11.1 5 13 5 15a7 7 0 0 0 7 7z"/>'),
  sun: svg('<circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="m17.66 17.66 1.41 1.41"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.34 17.66-1.41 1.41"/><path d="m19.07 4.93-1.41 1.41"/>'),
  smartphone: svg('<rect width="14" height="20" x="5" y="2" rx="2" ry="2"/><path d="M12 18h.01"/>'),
  devices: svg('<rect width="14" height="10" x="2" y="4" rx="2"/><path d="M6 18h6"/><rect width="7" height="12" x="15" y="8" rx="1.5"/>'),
  globe: svg('<circle cx="12" cy="12" r="10"/><path d="M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20"/><path d="M2 12h20"/>'),
  cloud: svg('<path d="M17.5 19H9a7 7 0 1 1 6.71-9h1.79a4.5 4.5 0 1 1 0 9Z"/>'),
  cloudOff: svg('<path d="m2 2 20 20"/><path d="M5.782 5.782A7 7 0 0 0 9 19h8.5a4.5 4.5 0 0 0 1.307-.193"/><path d="M21.532 16.5A4.5 4.5 0 0 0 17.5 10h-1.79A7.008 7.008 0 0 0 10.74 5.07"/>'),
  cloudCheck: svg('<path d="m17 15-5.5 5.5L9 18"/><path d="M5 17.743A7 7 0 1 1 15.71 10h1.79a4.5 4.5 0 0 1 1.5 8.742"/>'),
  cloudUpload: svg('<path d="M12 13v8"/><path d="M4 14.899A7 7 0 1 1 15.71 8h1.79a4.5 4.5 0 0 1 2.5 8.242"/><path d="m8 17 4-4 4 4"/>'),
  server: svg('<rect width="20" height="8" x="2" y="2" rx="2" ry="2"/><rect width="20" height="8" x="2" y="14" rx="2" ry="2"/><line x1="6" x2="6.01" y1="6" y2="6"/><line x1="6" x2="6.01" y1="18" y2="18"/>'),
  wifi: svg('<path d="M12 20h.01"/><path d="M2 8.82a15 15 0 0 1 20 0"/><path d="M5 12.859a10 10 0 0 1 14 0"/><path d="M8.5 16.429a5 5 0 0 1 7 0"/>'),
  terminal: svg('<polyline points="4 17 10 11 4 5"/><line x1="12" x2="20" y1="19" y2="19"/>'),
  puzzle: svg('<path d="M15.39 4.39a1 1 0 0 0 1.68-.474 2.5 2.5 0 1 1 3.014 3.015 1 1 0 0 0-.474 1.68l1.683 1.682a2.414 2.414 0 0 1 0 3.414L19.61 15.39a1 1 0 0 1-1.68-.474 2.5 2.5 0 1 0-3.014 3.015 1 1 0 0 1 .474 1.68l-1.683 1.682a2.414 2.414 0 0 1-3.414 0L8.61 19.61a1 1 0 0 0-1.68.474 2.5 2.5 0 1 1-3.014-3.015 1 1 0 0 0 .474-1.68l-1.683-1.682a2.414 2.414 0 0 1 0-3.414L4.39 8.61a1 1 0 0 1 1.68.474 2.5 2.5 0 1 0 3.014-3.015 1 1 0 0 1-.474-1.68l1.683-1.682a2.414 2.414 0 0 1 3.414 0z"/>'),
  pkg: svg('<path d="M11 21.73a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16V8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73z"/><path d="M12 22V12"/><path d="m3.3 7 7.703 4.734a2 2 0 0 0 1.994 0L20.7 7"/><path d="m7.5 4.27 9 5.15"/>'),
  wrench: svg('<path d="M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z"/>'),
  dashboard: svg('<rect width="7" height="9" x="3" y="3" rx="1"/><rect width="7" height="5" x="14" y="3" rx="1"/><rect width="7" height="9" x="14" y="12" rx="1"/><rect width="7" height="5" x="3" y="16" rx="1"/>'),
  trendingUp: svg('<polyline points="22 7 13.5 15.5 8.5 10.5 2 17"/><polyline points="16 7 22 7 22 13"/>'),
  barChart: svg('<line x1="18" x2="18" y1="20" y2="10"/><line x1="12" x2="12" y1="20" y2="4"/><line x1="6" x2="6" y1="20" y2="14"/>'),
  activity: svg('<path d="M22 12h-2.48a2 2 0 0 0-1.93 1.46l-2.35 8.36a.25.25 0 0 1-.48 0L9.24 2.18a.25.25 0 0 0-.48 0l-2.35 8.36A2 2 0 0 1 4.49 12H2"/>'),
  clock: svg('<circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/>'),
  calendarCheck: svg('<path d="M8 2v4"/><path d="M16 2v4"/><rect width="18" height="18" x="3" y="4" rx="2"/><path d="M3 10h18"/><path d="m9 16 2 2 4-4"/>'),
  warning: svg('<path d="m21.73 18-8-14a2 2 0 0 0-3.48 0l-8 14A2 2 0 0 0 4 21h16a2 2 0 0 0 1.73-3"/><path d="M12 9v4"/><path d="M12 17h.01"/>'),
  alertCircle: svg('<circle cx="12" cy="12" r="10"/><line x1="12" x2="12" y1="8" y2="12"/><line x1="12" x2="12.01" y1="16" y2="16"/>'),
  square: svg('<rect width="18" height="18" x="3" y="3" rx="2"/>'),
  rss: svg('<path d="M4 11a9 9 0 0 1 9 9"/><path d="M4 4a16 16 0 0 1 16 16"/><circle cx="5" cy="19" r="1"/>'),
  doorOpen: svg('<path d="M13 4h3a2 2 0 0 1 2 2v14"/><path d="M2 20h3"/><path d="M13 20h9"/><path d="M10 12v.01"/><path d="M13 4.562v16.157a1 1 0 0 1-1.242.97L5 20V5.562a2 2 0 0 1 1.515-1.94l4-1A2 2 0 0 1 13 4.561Z"/>'),
  android: svg('<path d="m5 16 1.5-3"/><path d="m19 16-1.5-3"/><path d="M6 14h12"/><path d="M7 10h10a5 5 0 0 0-10 0v4"/><line x1="9" y1="6" x2="8" y2="3"/><line x1="15" y1="6" x2="16" y2="3"/>'),
};

const MATERIAL_TO_SVG = {
  // ── 复用 PLAYER_ICONS，保证播放页与全局线条风格完全一致 ──
  play_arrow: PLAYER_ICONS.play,
  play: PLAYER_ICONS.play,
  pause: PLAYER_ICONS.pause,
  skip_previous: PLAYER_ICONS.prev,
  skip_next: PLAYER_ICONS.next,
  play_circle: PLAYER_ICONS.playCircle,
  play_circle_outline: PLAYER_ICONS.playCircle,
  pause_circle: PLAYER_ICONS.pauseCircle,
  pause_circle_outline: PLAYER_ICONS.pauseCircle,
  keyboard_arrow_down: PLAYER_ICONS.chevronDown,
  expand_more: PLAYER_ICONS.chevronDown,
  keyboard_arrow_up: PLAYER_ICONS.chevronUp,
  expand_less: PLAYER_ICONS.chevronUp,
  chevron_right: PLAYER_ICONS.chevronRight,
  close: PLAYER_ICONS.close,
  clear: PLAYER_ICONS.close,
  cast: PLAYER_ICONS.cast,
  cast_connected: PLAYER_ICONS.castConnected,
  more_vert: PLAYER_ICONS.moreVertical,
  more_horiz: PLAYER_ICONS.moreHorizontal,
  auto_awesome: PLAYER_ICONS.sparkles,
  stars: PLAYER_ICONS.sparkles,
  favorite_border: PLAYER_ICONS.heart,
  favorite: PLAYER_ICONS.heartFilled,
  playlist_add: PLAYER_ICONS.listPlus,
  library_add: PLAYER_ICONS.listPlus,
  queue: PLAYER_ICONS.listPlus,
  comment: PLAYER_ICONS.messageCircle,
  chat_bubble_outline: PLAYER_ICONS.messageCircle,
  chat: PLAYER_ICONS.messageCircle,
  repeat: PLAYER_ICONS.repeat,
  repeat_one: PLAYER_ICONS.repeatOne,
  arrow_forward: PLAYER_ICONS.arrowRight,
  shuffle: PLAYER_ICONS.shuffle,
  queue_music: PLAYER_ICONS.listMusic,
  library_music: PLAYER_ICONS.listMusic,
  music_note: PLAYER_ICONS.musicNote,
  lyrics: PLAYER_ICONS.lyrics,
  graphic_eq: PLAYER_ICONS.audioLines,
  equalizer: PLAYER_ICONS.audioLines,
  translate: PLAYER_ICONS.translate,
  star_border: PLAYER_ICONS.star,
  star_outline: PLAYER_ICONS.star,
  star: PLAYER_ICONS.starFill,
  volume_up: PLAYER_ICONS.speaker,
  surround_sound: PLAYER_ICONS.speaker,
  local_fire_department: PLAYER_ICONS.flame,
  thumb_up_off_alt: PLAYER_ICONS.thumbUp,
  subtitles: PLAYER_ICONS.subtitles,
  edit: PLAYER_ICONS.penLine,
  edit_note: PLAYER_ICONS.penLine,
  image: PLAYER_ICONS.image,
  wallpaper: PLAYER_ICONS.image,
  photo: PLAYER_ICONS.image,
  tune: PLAYER_ICONS.sliders,
  dark_mode: PLAYER_ICONS.moon,
  share: PLAYER_ICONS.share,
  menu_book: PLAYER_ICONS.bookOpen,
  notes: PLAYER_ICONS.fileText,
  info: PLAYER_ICONS.info,
  download: PLAYER_ICONS.download,
  file_download: PLAYER_ICONS.download,
  check: PLAYER_ICONS.check,
  done: PLAYER_ICONS.check,

  // ── 导航与方向 ──
  home: EXTRA_SVGS.home,
  search: EXTRA_SVGS.search,
  search_off: EXTRA_SVGS.searchOff,
  explore: EXTRA_SVGS.explore,
  arrow_back: EXTRA_SVGS.arrowBack,
  arrow_upward: EXTRA_SVGS.arrowUpward,
  arrow_downward: EXTRA_SVGS.arrowDownward,
  arrow_outward: EXTRA_SVGS.arrowOutward,
  chevron_left: EXTRA_SVGS.chevronLeft,
  open_in_new: EXTRA_SVGS.openInNew,
  sort: EXTRA_SVGS.sort,
  refresh: EXTRA_SVGS.refresh,
  sync: EXTRA_SVGS.refresh,
  restore: EXTRA_SVGS.restore,
  menu: EXTRA_SVGS.menu,

  // ── 用户与社区 ──
  person: EXTRA_SVGS.person,
  person_add: EXTRA_SVGS.personAdd,
  people: EXTRA_SVGS.users,
  group: EXTRA_SVGS.users,
  groups: EXTRA_SVGS.users,
  badge: EXTRA_SVGS.badge,
  passport: EXTRA_SVGS.badge,
  manage_accounts: EXTRA_SVGS.manageAccounts,
  admin_panel_settings: EXTRA_SVGS.shieldCheck,
  verified_user: EXTRA_SVGS.shieldCheck,
  shield: EXTRA_SVGS.shield,
  lock: EXTRA_SVGS.lock,
  lock_person: EXTRA_SVGS.lock,
  lock_open: EXTRA_SVGS.lockOpen,
  key: EXTRA_SVGS.key,
  password: EXTRA_SVGS.password,
  fingerprint: EXTRA_SVGS.fingerprint,
  login: EXTRA_SVGS.login,
  logout: EXTRA_SVGS.logout,
  block: EXTRA_SVGS.block,
  flag: EXTRA_SVGS.flag,
  gavel: EXTRA_SVGS.gavel,
  workspace_premium: EXTRA_SVGS.award,
  military_tech: EXTRA_SVGS.award,
  emoji_events: EXTRA_SVGS.crown,
  volunteer_activism: EXTRA_SVGS.heartHandshake,
  face_retouching_natural: PLAYER_ICONS.sparkles,
  forum: EXTRA_SVGS.messageSquare,
  campaign: EXTRA_SVGS.campaign,
  mail: EXTRA_SVGS.mail,
  mail_outline: EXTRA_SVGS.mail,
  feedback: EXTRA_SVGS.messageSquare,
  help_outline: EXTRA_SVGS.helpCircle,
  quiz: EXTRA_SVGS.helpCircle,
  location_on: EXTRA_SVGS.mapPin,
  meeting_room: EXTRA_SVGS.doorOpen,

  // ── 音乐、音频与媒体 ──
  album: EXTRA_SVGS.disc,
  artist: EXTRA_SVGS.person,
  radio: EXTRA_SVGS.radio,
  podcasts: EXTRA_SVGS.podcast,
  headphones: EXTRA_SVGS.headphones,
  mic: EXTRA_SVGS.mic,
  videocam: EXTRA_SVGS.videocam,
  smart_display: EXTRA_SVGS.tv,
  tv: EXTRA_SVGS.tv,
  high_quality: EXTRA_SVGS.hq,
  spatial_audio_off: EXTRA_SVGS.spatialOff,
  volume_down: EXTRA_SVGS.volumeDown,
  volume_off: EXTRA_SVGS.volumeOff,
  volume_mute: EXTRA_SVGS.volumeMute,
  heart_broken: EXTRA_SVGS.heartCrack,
  thumb_up: EXTRA_SVGS.thumbUpFilled,

  // ── 操作与表单 ──
  add: EXTRA_SVGS.plus,
  add_circle: EXTRA_SVGS.plusCircle,
  add_circle_outline: EXTRA_SVGS.plusCircle,
  remove: EXTRA_SVGS.minus,
  remove_circle_outline: EXTRA_SVGS.minusCircle,
  check_circle: EXTRA_SVGS.checkCircle,
  radio_button_checked: EXTRA_SVGS.radioOn,
  radio_button_unchecked: EXTRA_SVGS.radioOff,
  delete: EXTRA_SVGS.trash,
  delete_outline: EXTRA_SVGS.trash,
  restore_from_trash: EXTRA_SVGS.restore,
  save: EXTRA_SVGS.save,
  content_copy: EXTRA_SVGS.copy,
  link: EXTRA_SVGS.link,
  push_pin: EXTRA_SVGS.pin,
  tag: EXTRA_SVGS.tag,
  archive: EXTRA_SVGS.archive,
  unarchive: EXTRA_SVGS.unarchive,
  photo_camera: EXTRA_SVGS.camera,
  qr_code_2: EXTRA_SVGS.qrCode,
  preview: EXTRA_SVGS.eye,
  visibility: EXTRA_SVGS.eye,
  visibility_off: EXTRA_SVGS.eyeOff,
  send: EXTRA_SVGS.send,
  upload: EXTRA_SVGS.upload,
  format_quote: EXTRA_SVGS.quote,

  // ── 编辑器 / 排版 ──
  title: EXTRA_SVGS.heading,
  format_bold: EXTRA_SVGS.bold,
  format_italic: EXTRA_SVGS.italic,
  code: EXTRA_SVGS.code,
  format_list_bulleted: EXTRA_SVGS.listBullet,
  format_list_numbered: EXTRA_SVGS.listOrdered,
  format_size: EXTRA_SVGS.textSize,
  horizontal_rule: EXTRA_SVGS.minusRule,

  // ── 系统、网络、统计与状态 ──
  settings: EXTRA_SVGS.settings,
  palette: EXTRA_SVGS.palette,
  blur_on: EXTRA_SVGS.droplet,
  spa: EXTRA_SVGS.droplet,
  light_mode: EXTRA_SVGS.sun,
  android: EXTRA_SVGS.android,
  smartphone: EXTRA_SVGS.smartphone,
  phone_android: EXTRA_SVGS.smartphone,
  devices: EXTRA_SVGS.devices,
  public: EXTRA_SVGS.globe,
  language: EXTRA_SVGS.globe,
  cloud: EXTRA_SVGS.cloud,
  cloud_off: EXTRA_SVGS.cloudOff,
  cloud_done: EXTRA_SVGS.cloudCheck,
  cloud_upload: EXTRA_SVGS.cloudUpload,
  dns: EXTRA_SVGS.server,
  network_check: EXTRA_SVGS.wifi,
  system_update: PLAYER_ICONS.download,
  developer_mode: EXTRA_SVGS.terminal,
  extension: EXTRA_SVGS.puzzle,
  inventory_2: EXTRA_SVGS.pkg,
  cleaning_services: EXTRA_SVGS.wrench,
  construction: EXTRA_SVGS.wrench,
  dashboard: EXTRA_SVGS.dashboard,
  trending_up: EXTRA_SVGS.trendingUp,
  insights: EXTRA_SVGS.trendingUp,
  leaderboard: EXTRA_SVGS.barChart,
  monitor_heart: EXTRA_SVGS.activity,
  schedule: EXTRA_SVGS.clock,
  today: EXTRA_SVGS.calendarCheck,
  warning_amber: EXTRA_SVGS.warning,
  error_outline: EXTRA_SVGS.alertCircle,
  report_problem: EXTRA_SVGS.warning,
  crop_square: EXTRA_SVGS.square,
  dynamic_feed: EXTRA_SVGS.rss,
};

const ICON_SELECTOR = '.material-icons-outlined, .material-icons, .material-icons-round, .mi';
const MDUI_ICON_SELECTOR = 'mdui-button[icon], mdui-button[end-icon], mdui-button-icon[icon], mdui-button-icon[selected-icon]';
const SVG_CACHE = new Map();
let initialized = false;
let hydrating = false;

/** 规范化 Material / 自定义图标名称（去除风格后缀）。 */
export function normalizeIconName(name) {
  return String(name || '')
    .trim()
    .replace(/--(?:outlined|round|sharp|two-tone|filled)$/, '');
}

/** 按图标名称获取统一的 Lucide / Feather 矢量 SVG 字符串。 */
export function getGlobalIconSvg(name) {
  const key = normalizeIconName(name);
  if (!key) return '';
  return MATERIAL_TO_SVG[key] || PLAYER_ICONS[key] || '';
}

/** 渲染带 `.cm-ic` 容器的全局矢量图标 HTML。 */
export function globalIcon(name, extraClass = '') {
  const key = normalizeIconName(name);
  const markup = getGlobalIconSvg(key);
  const cls = extraClass ? `cm-ic ${extraClass}` : 'cm-ic';
  return `<span class="${cls}" data-cm-icon="${key}" aria-hidden="true">${markup}</span>`;
}

function cloneIconSvg(key, svgHtml) {
  let cached = SVG_CACHE.get(key);
  if (!cached) {
    const tpl = document.createElement('template');
    tpl.innerHTML = svgHtml;
    const node = tpl.content.firstElementChild;
    if (!node) return null;
    node.classList.add('cm-ic-svg');
    SVG_CACHE.set(key, node);
    cached = node;
  }
  return cached.cloneNode(true);
}

function hydrateIconEl(el) {
  if (!el || el.nodeType !== 1) return;
  const textNodes = [];
  let raw = '';
  for (let n = el.firstChild; n; n = n.nextSibling) {
    if (n.nodeType === 3) {
      const t = n.nodeValue;
      if (t && t.trim()) {
        raw += t;
        textNodes.push(n);
      } else if (textNodes.length) {
        textNodes.push(n);
      }
    }
  }
  raw = normalizeIconName(raw);
  if (!raw) return;

  const svgHtml = getGlobalIconSvg(raw);
  if (!svgHtml) return;

  for (const tn of textNodes) {
    if (tn.parentNode === el) el.removeChild(tn);
  }
  const toRemove = [];
  for (let n = el.firstChild; n; n = n.nextSibling) {
    if (n.nodeType === 1 && n.classList && n.classList.contains('cm-ic-svg')) {
      toRemove.push(n);
    }
  }
  for (const old of toRemove) el.removeChild(old);

  const svgEl = cloneIconSvg(raw, svgHtml);
  if (svgEl) el.insertBefore(svgEl, el.firstChild);
  el.setAttribute('data-cm-icon', raw);
  el.classList.add('cm-ic');
}

function findDirectSlotEl(el, slotKey) {
  for (let n = el.firstChild; n; n = n.nextSibling) {
    if (n.nodeType === 1 && n.getAttribute('data-cm-mdui-slot') === slotKey) return n;
  }
  return null;
}

function hasCustomMduiContent(el, slotName) {
  for (let n = el.firstChild; n; n = n.nextSibling) {
    if (n.nodeType !== 1) continue;
    if (n.hasAttribute('data-cm-mdui-slot')) continue;
    if (!slotName && !n.getAttribute('slot')) return true;
    if (slotName && n.getAttribute('slot') === slotName) return true;
  }
  return false;
}

function syncMduiSlot(el, attrName, slotKey, slotAttrValue) {
  const attrVal = el.getAttribute(attrName);
  const existing = findDirectSlotEl(el, slotKey);
  if (!attrVal) {
    if (existing) el.removeChild(existing);
    return;
  }
  const key = normalizeIconName(attrVal);
  const svgHtml = getGlobalIconSvg(key);
  if (!svgHtml) {
    if (existing) el.removeChild(existing);
    return;
  }
  if (hasCustomMduiContent(el, slotAttrValue)) return;

  let slotEl = existing;
  if (!slotEl) {
    slotEl = document.createElement('span');
    slotEl.className = 'cm-ic cm-mdui-ic';
    slotEl.setAttribute('data-cm-mdui-slot', slotKey);
    slotEl.setAttribute('aria-hidden', 'true');
    if (slotAttrValue) slotEl.setAttribute('slot', slotAttrValue);
    el.appendChild(slotEl);
  }
  if (slotEl.getAttribute('data-cm-icon') !== key || !slotEl.firstElementChild) {
    while (slotEl.firstChild) slotEl.removeChild(slotEl.firstChild);
    const svgEl = cloneIconSvg(key, svgHtml);
    if (svgEl) slotEl.appendChild(svgEl);
    slotEl.setAttribute('data-cm-icon', key);
  }
}

function hydrateMduiIconEl(el) {
  if (!el || el.nodeType !== 1) return;
  const tag = el.tagName;
  if (tag === 'MDUI-BUTTON') {
    syncMduiSlot(el, 'icon', 'icon', 'icon');
    syncMduiSlot(el, 'end-icon', 'end-icon', 'end-icon');
  } else if (tag === 'MDUI-BUTTON-ICON') {
    syncMduiSlot(el, 'icon', 'default', '');
    syncMduiSlot(el, 'selected-icon', 'selected-icon', 'selected-icon');
  }
}

/** 对指定根节点及其后代执行全站矢量图标水合。 */
export function hydrateIcons(root = document.body) {
  if (!root || root.nodeType !== 1) return;
  const prevHydrating = hydrating;
  hydrating = true;
  try {
    if (root.matches(ICON_SELECTOR)) hydrateIconEl(root);
    if (root.tagName === 'MDUI-BUTTON' || root.tagName === 'MDUI-BUTTON-ICON') {
      hydrateMduiIconEl(root);
    }
    const iconEls = root.querySelectorAll(ICON_SELECTOR);
    for (let i = 0; i < iconEls.length; i += 1) hydrateIconEl(iconEls[i]);
    const mduiEls = root.querySelectorAll(MDUI_ICON_SELECTOR);
    for (let i = 0; i < mduiEls.length; i += 1) hydrateMduiIconEl(mduiEls[i]);
  } finally {
    hydrating = prevHydrating;
  }
}

/** 初始化全站 Lucide / Feather 图标替换与 DOM 增量监听。 */
export function initGlobalIcons() {
  if (initialized) return;
  initialized = true;
  if (typeof document === 'undefined' || !document.body) return;

  hydrateIcons(document.body);
  if (typeof MutationObserver === 'undefined') return;

  const observer = new MutationObserver(records => {
    if (hydrating) return;
    hydrating = true;
    try {
      for (let i = 0; i < records.length; i += 1) {
        const record = records[i];
        if (record.type === 'childList') {
          const target = record.target;
          if (target && target.nodeType === 1 && target.matches(ICON_SELECTOR)) {
            hydrateIconEl(target);
          }
          const added = record.addedNodes;
          for (let j = 0; j < added.length; j += 1) {
            const node = added[j];
            if (node.nodeType === 1) {
              hydrateIcons(node);
            } else if (node.nodeType === 3 && target && target.nodeType === 1 && target.matches(ICON_SELECTOR)) {
              hydrateIconEl(target);
            }
          }
        } else if (record.type === 'characterData') {
          const parent = record.target && record.target.parentElement;
          if (parent && parent.matches(ICON_SELECTOR)) hydrateIconEl(parent);
        } else if (record.type === 'attributes') {
          const target = record.target;
          if (target && target.nodeType === 1 && (target.tagName === 'MDUI-BUTTON' || target.tagName === 'MDUI-BUTTON-ICON')) {
            hydrateMduiIconEl(target);
          }
        }
      }
    } finally {
      hydrating = false;
    }
  });

  observer.observe(document.body, {
    childList: true,
    subtree: true,
    characterData: true,
    attributes: true,
    attributeFilter: ['icon', 'end-icon', 'selected-icon'],
  });
}
