'use strict';

const $ = (id) => document.getElementById(id);

const CODEC_LABELS = { ANY: 'Automatique', H264: 'H.264 (compatible partout)', VP9: 'VP9', AV1: 'AV1 (plus léger, récent)' };
const AUDIO_HINTS = {
  MP3: 'Lisible sur tous les appareils.',
  M4A: 'Idéal sur iPhone, Mac et Apple Music.',
  OPUS: 'Meilleure qualité à taille égale ; moins compatible avec les vieux appareils.',
  FLAC: 'Sans perte de conversion. La qualité reste limitée par celle de la source.',
  WAV: 'Non compressé : fichiers très lourds. La qualité reste limitée par celle de la source.',
};
const STATUS_LABELS = {
  QUEUED: 'En attente…', DOWNLOADING: 'Téléchargement…', PROCESSING: 'Traitement…',
  DONE: 'Terminé', FAILED: 'Échec', CANCELLED: 'Annulé',
};

const STANDARD_HEIGHTS = [4320, 2160, 1440, 1080, 720, 480, 360];

let currentInfo = null;     // vidéo affichée
let currentPlaylist = null; // playlist affichée
let analyzedUrl = '';
let mode = 'AUTO';
const jobElements = new Map();

/* ---------- Outils installés ---------- */

fetch('/api/status').then((r) => r.json()).then((status) => {
  const missing = [];
  if (!status.ytDlp) missing.push('yt-dlp');
  if (!status.ffmpeg) missing.push('ffmpeg');
  if (missing.length) {
    const warning = $('tools-warning');
    warning.textContent = `Outil manquant : ${missing.join(' et ')}. Installe-le avec : brew install ${missing.join(' ')}`;
    warning.hidden = false;
  }
  $('download-dir').textContent = `Les fichiers sont enregistrés dans ${status.downloadDir}`;
});

/* ---------- Analyse du lien ---------- */

$('url-form').addEventListener('submit', (event) => {
  event.preventDefault();
  analyze();
});

$('url').addEventListener('paste', () => setTimeout(analyze, 0));

$('paste').addEventListener('click', async () => {
  try {
    const text = (await navigator.clipboard.readText()).trim();
    if (text) {
      $('url').value = text;
      analyze();
    }
  } catch {
    $('url').focus(); // le navigateur a refusé l'accès au presse-papiers : Cmd+V reste possible
  }
});

async function analyze(videoOnly = false) {
  const url = $('url').value.trim();
  if (!url || $('analyze').disabled) return;
  $('analyze').disabled = true;
  $('analyze').textContent = 'Analyse…';
  $('info-error').hidden = true;
  $('list-hint').hidden = true;
  try {
    const response = await fetch('/api/info', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url, videoOnly }),
    });
    const body = await response.json();
    if (!response.ok) throw new Error(body.error || 'Lien impossible à lire');
    analyzedUrl = url;
    if (body.type === 'playlist') showPlaylist(body.playlist); else showPreview(body.video);
    showListHint(url, body.type);
  } catch (error) {
    $('preview').hidden = true;
    $('info-error').textContent = error.message;
    $('info-error').hidden = false;
  } finally {
    $('analyze').disabled = false;
    $('analyze').textContent = 'Analyser';
  }
}

/** Un lien YouTube « watch?v=…&list=… » désigne une vidéo ET une playlist : on propose l'autre choix. */
function showListHint(url, type) {
  const both = /[?&]v=/.test(url) && /[?&]list=/.test(url);
  if (!both) return;
  const playlist = type === 'playlist';
  $('list-hint-text').textContent = playlist
    ? 'Ce lien est une vidéo dans une playlist : toute la playlist est affichée.'
    : 'Ce lien fait partie d\'une playlist.';
  $('list-hint-action').textContent = playlist ? 'Seulement cette vidéo' : 'Voir toute la playlist';
  $('list-hint-action').onclick = () => analyze(playlist);
  $('list-hint').hidden = false;
}

function showPreview(info) {
  currentInfo = info;
  currentPlaylist = null;
  $('video-head').hidden = false;
  $('playlist-head').hidden = true;
  const thumbUrl = safeUrl(info.thumbnailUrl);
  if (thumbUrl) $('thumb').src = thumbUrl; else $('thumb').removeAttribute('src');
  $('thumb').hidden = !thumbUrl;
  $('title').textContent = info.title || 'Sans titre';
  $('site').textContent = info.site || '';
  $('meta').textContent = [info.uploader, formatDuration(info.durationSeconds)]
    .filter(Boolean).join(' · ');

  const height = $('height');
  height.replaceChildren(option('', 'La meilleure'));
  for (const h of info.availableHeights) height.append(option(h, heightLabel(h)));

  const codec = $('codec');
  codec.replaceChildren(option('ANY', CODEC_LABELS.ANY));
  for (const c of info.videoCodecs) codec.append(option(c, CODEC_LABELS[c]));

  $('hdr-label').hidden = !info.hdrAvailable;
  $('hdr').checked = false;
  updateVideoHints();
  updateAudioHint();
  updateDownloadLabel();
  restartAnimation($('preview'));
  $('preview').hidden = false;
}

function showPlaylist(playlist) {
  currentPlaylist = playlist;
  currentInfo = null;
  $('video-head').hidden = true;
  $('playlist-head').hidden = false;
  $('pl-title').textContent = playlist.title;
  $('pl-site').textContent = playlist.site || '';
  $('pl-meta').textContent = [playlist.uploader, `${playlist.entries.length} vidéos`].filter(Boolean).join(' · ');
  $('pl-folder').checked = true;

  const list = $('pl-entries');
  list.replaceChildren();
  for (const entry of playlist.entries) {
    const item = $('entry-template').content.firstElementChild.cloneNode(true);
    item.dataset.index = entry.index;
    item.querySelector('.pl-index').textContent = entry.index;
    item.querySelector('.pl-name').textContent = entry.title;
    item.querySelector('.pl-duration').textContent = formatDuration(entry.durationSeconds) || '';
    const img = item.querySelector('img');
    const thumb = safeUrl(entry.thumbnailUrl);
    if (thumb) { img.src = thumb; img.loading = 'lazy'; } else img.removeAttribute('src');
    item.querySelector('input').addEventListener('change', updateSelection);
    list.append(item);
  }

  // Les formats exacts ne sont connus qu'au téléchargement de chaque vidéo : on propose les choix courants.
  $('height').replaceChildren(option('', 'La meilleure'), ...STANDARD_HEIGHTS.map((h) => option(h, heightLabel(h))));
  $('codec').replaceChildren(...['ANY', 'H264', 'VP9', 'AV1'].map((c) => option(c, CODEC_LABELS[c])));
  $('hdr-label').hidden = false;
  $('hdr').checked = false;
  updateVideoHints();
  updateAudioHint();
  updateSelection();
  restartAnimation($('preview'));
  $('preview').hidden = false;
}

$('pl-all').addEventListener('change', () => {
  $('pl-entries').querySelectorAll('input').forEach((box) => { box.checked = $('pl-all').checked; });
  updateSelection();
});

function selectedEntries() {
  if (!currentPlaylist) return [];
  const chosen = new Set([...$('pl-entries').querySelectorAll('li')]
    .filter((li) => li.querySelector('input').checked)
    .map((li) => Number(li.dataset.index)));
  return currentPlaylist.entries.filter((entry) => chosen.has(entry.index));
}

function updateSelection() {
  const total = currentPlaylist ? currentPlaylist.entries.length : 0;
  const count = selectedEntries().length;
  $('pl-count').textContent = `${count} / ${total} sélectionnée${count > 1 ? 's' : ''}`;
  $('pl-all').checked = count === total && total > 0;
  $('pl-all').indeterminate = count > 0 && count < total;
  updateDownloadLabel();
}

function updateDownloadLabel() {
  if (!currentPlaylist) {
    $('download-label').textContent = 'Télécharger';
    $('download').disabled = false;
    return;
  }
  const count = selectedEntries().length;
  $('download-label').textContent = count ? `Télécharger ${count} vidéo${count > 1 ? 's' : ''}` : 'Aucune vidéo choisie';
  $('download').disabled = count === 0;
}

function restartAnimation(element) {
  element.style.animation = 'none';
  void element.offsetWidth;
  element.style.animation = '';
}

/* ---------- Options ---------- */

document.querySelectorAll('.mode').forEach((button) => {
  button.addEventListener('click', () => {
    mode = button.dataset.mode;
    const buttons = [...document.querySelectorAll('.mode')];
    buttons.forEach((b) => b.classList.toggle('active', b === button));
    document.querySelector('.modes').dataset.active = String(buttons.indexOf(button));
    document.querySelectorAll('.options').forEach((o) => { o.hidden = o.dataset.for !== mode; });
  });
});

$('container').addEventListener('change', updateVideoHints);
$('codec').addEventListener('change', updateVideoHints);
$('audio-format').addEventListener('change', updateAudioHint);

function updateVideoHints() {
  // Le WebM n'accepte pas le H.264
  const webm = $('container').value === 'WEBM';
  const h264 = $('codec').querySelector('option[value="H264"]');
  if (h264) h264.disabled = webm;
  if (webm && $('codec').value === 'H264') $('codec').value = 'ANY';

  const hints = [];
  if ($('container').value === 'MP4' && $('codec').value === 'H264') {
    hints.push('Le choix le plus sûr pour lire la vidéo sur n\'importe quel appareil.');
  }
  if ($('codec').value === 'AV1') hints.push('AV1 demande un appareil récent (Mac M1 ou plus récent : OK).');
  if (currentPlaylist) hints.push('Réglages appliqués à chaque vidéo : si une combinaison n\'existe pas, la plus proche est prise.');
  else if (currentInfo && !currentInfo.videoCodecs.length) hints.push('Ce site n\'indique pas ses codecs : le meilleur disponible sera pris.');
  $('codec-hint').textContent = hints.join(' ');
}

function updateAudioHint() {
  $('audio-hint').textContent = AUDIO_HINTS[$('audio-format').value];
}

function currentOptions() {
  if (mode === 'VIDEO') {
    return {
      mode,
      container: $('container').value,
      videoCodec: $('codec').value,
      maxHeight: $('height').value ? Number($('height').value) : null,
      hdr: $('hdr').checked,
    };
  }
  if (mode === 'AUDIO') return { mode, audioFormat: $('audio-format').value };
  return { mode: 'AUTO' };
}

/* ---------- Téléchargement ---------- */

$('download').addEventListener('click', async () => {
  if (!currentInfo && !currentPlaylist) return;
  const button = $('download');
  button.disabled = true;
  try {
    let response;
    if (currentPlaylist) {
      response = await postJson('/api/jobs/playlist', {
        url: currentPlaylist.webpageUrl || analyzedUrl,
        title: currentPlaylist.title,
        useFolder: $('pl-folder').checked,
        items: selectedEntries().map((e) => ({ index: e.index, url: e.url, title: e.title, thumbnailUrl: e.thumbnailUrl })),
        options: currentOptions(),
      });
    } else {
      response = await postJson('/api/jobs', {
        url: currentInfo.webpageUrl || analyzedUrl,
        title: currentInfo.title,
        thumbnailUrl: currentInfo.thumbnailUrl,
        options: currentOptions(),
      });
    }
    if (!response.ok) {
      const body = await response.json().catch(() => ({}));
      throw new Error(body.error || 'Impossible de lancer le téléchargement');
    }
    // Le flux en direct a souvent déjà affiché ces téléchargements, avec un état plus récent.
    const created = await response.json();
    for (const job of [].concat(created)) if (!jobElements.has(job.id)) renderJob(job);
    showTab('jobs');
  } catch (error) {
    $('info-error').textContent = error.message;
    $('info-error').hidden = false;
  } finally {
    updateDownloadLabel();
    if (!currentPlaylist) button.disabled = false;
  }
});

function postJson(url, body) {
  return fetch(url, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) });
}

$('clear').addEventListener('click', () => fetch('/api/jobs', { method: 'DELETE' }));

/* ---------- Suivi en direct ---------- */

const stream = new EventSource('/api/jobs/stream');
stream.addEventListener('job', (event) => renderJob(JSON.parse(event.data)));
stream.addEventListener('cleared', () => {
  for (const [id, element] of jobElements) {
    if (element.dataset.finished === 'true') {
      element.remove();
      jobElements.delete(id);
    }
  }
  updateEmptyState();
});

function renderJob(job) {
  let element = jobElements.get(job.id);
  if (!element) {
    element = $('job-template').content.firstElementChild.cloneNode(true);
    element.querySelector('.cancel').addEventListener('click', () => {
      fetch(`/api/jobs/${encodeURIComponent(job.id)}`, { method: 'DELETE' });
    });
    jobElements.set(job.id, element);
    $('jobs').prepend(element);
  }
  const finished = ['DONE', 'FAILED', 'CANCELLED'].includes(job.status);
  element.dataset.finished = String(finished);
  element.className = `job card ${job.status.toLowerCase()}`;

  const thumb = element.querySelector('.job-thumb');
  const thumbUrl = safeUrl(job.thumbnailUrl);
  if (thumbUrl) thumb.src = thumbUrl; else thumb.removeAttribute('src');
  element.querySelector('.job-title').textContent = job.title || job.url;
  element.querySelector('.job-format').textContent =
    [job.folder ? `📁 ${job.folder}` : null, describeOptions(job.options)].filter(Boolean).join(' · ');

  const bar = element.querySelector('.bar');
  const known = job.percent >= 0;
  bar.classList.toggle('indeterminate', !finished && (!known || job.status === 'PROCESSING' || job.status === 'QUEUED'));
  element.querySelector('.bar-fill').style.width = finished
    ? (job.status === 'DONE' ? '100%' : '0')
    : (known && job.status === 'DOWNLOADING' ? `${job.percent.toFixed(1)}%` : '');

  element.querySelector('.job-status').textContent = statusText(job);

  const save = element.querySelector('.save');
  save.hidden = job.status !== 'DONE';
  if (job.status === 'DONE') save.href = `/api/jobs/${encodeURIComponent(job.id)}/file`;
  element.querySelector('.cancel').hidden = finished;
  if (finished && element.dataset.wasFinished !== 'true') {
    element.dataset.wasFinished = 'true';
    scheduleHistoryRefresh();
  }
  updateEmptyState();
}

function statusText(job) {
  switch (job.status) {
    case 'DOWNLOADING': {
      const parts = [];
      if (job.part > 1) parts.push(`Flux ${job.part}`);
      if (job.percent >= 0) parts.push(`${job.percent.toFixed(1)} %`);
      if (job.speedBytesPerSecond) parts.push(`${formatBytes(job.speedBytesPerSecond)}/s`);
      if (job.etaSeconds != null) parts.push(`reste ${formatDuration(job.etaSeconds)}`);
      return parts.length ? parts.join(' · ') : STATUS_LABELS.DOWNLOADING;
    }
    case 'PROCESSING': return `${job.step || 'Traitement'}…`;
    case 'DONE': return `Terminé : ${job.fileName}`;
    case 'FAILED': return job.error || STATUS_LABELS.FAILED;
    default: return STATUS_LABELS[job.status];
  }
}

function describeOptions(options) {
  if (!options) return '';
  if (options.mode === 'AUDIO') return `Audio ${options.audioFormat}`;
  if (options.mode === 'VIDEO') {
    return [
      options.container,
      options.videoCodec !== 'ANY' ? CODEC_LABELS[options.videoCodec].split(' ')[0] : null,
      options.maxHeight ? heightLabel(options.maxHeight) : 'meilleure résolution',
      options.hdr ? 'HDR' : null,
    ].filter(Boolean).join(' · ');
  }
  return 'Meilleure qualité';
}

function updateEmptyState() {
  $('no-jobs').hidden = jobElements.size > 0;
  const active = [...jobElements.values()].filter((el) => el.dataset.finished !== 'true').length;
  $('jobs-badge').textContent = active;
  $('jobs-badge').hidden = active === 0;
}

/* ---------- Onglets ---------- */

document.querySelectorAll('.tab').forEach((tab) => tab.addEventListener('click', () => showTab(tab.dataset.tab)));

function showTab(name) {
  document.querySelectorAll('.tab').forEach((tab) => tab.classList.toggle('active', tab.dataset.tab === name));
  $('tab-jobs').hidden = name !== 'jobs';
  $('tab-history').hidden = name !== 'history';
  $('clear').hidden = name !== 'jobs';
  if (name === 'history') loadHistory();
}

/* ---------- Historique ---------- */

let historyPage = 0;
let historyQuery = '';
let historyTimer = null;
let historyRequest = 0;

$('history-search').addEventListener('input', () => {
  clearTimeout(historyTimer);
  historyTimer = setTimeout(() => {
    historyQuery = $('history-search').value.trim();
    loadHistory();
  }, 250);
});

$('history-more').addEventListener('click', () => loadHistory(historyPage + 1));

$('history-clear').addEventListener('click', async () => {
  const button = $('history-clear');
  // Deux clics pour vider : évite de tout perdre sur un clic malencontreux
  if (button.dataset.confirm !== 'true') {
    button.dataset.confirm = 'true';
    button.textContent = 'Confirmer ?';
    button.classList.add('danger');
    setTimeout(() => resetClearButton(), 4000);
    return;
  }
  resetClearButton();
  await fetch('/api/history', { method: 'DELETE' });
  loadHistory();
});

function resetClearButton() {
  const button = $('history-clear');
  button.dataset.confirm = 'false';
  button.textContent = 'Vider l\'historique';
  button.classList.remove('danger');
}

function scheduleHistoryRefresh() {
  if ($('tab-history').hidden) return;
  clearTimeout(historyTimer);
  historyTimer = setTimeout(() => loadHistory(), 500);
}

async function loadHistory(page = 0) {
  const request = ++historyRequest;
  const params = new URLSearchParams({ page, size: 30 });
  if (historyQuery) params.set('q', historyQuery);
  const response = await fetch(`/api/history?${params}`);
  if (!response.ok || request !== historyRequest) return;
  const data = await response.json();
  historyPage = page;
  if (page === 0) $('history').replaceChildren();
  for (const item of data.items) $('history').append(historyElement(item));
  $('history-more').hidden = !data.hasMore;
  const empty = $('history').children.length === 0;
  $('no-history').hidden = !empty;
  $('no-history-text').textContent = historyQuery ? 'Aucun résultat.' : 'L\'historique est vide.';
  $('history-clear').hidden = empty && !historyQuery;
}

function historyElement(item) {
  const element = $('history-template').content.firstElementChild.cloneNode(true);
  const failed = item.status !== 'DONE';
  element.classList.toggle('failed', failed);
  const thumb = element.querySelector('.job-thumb');
  const thumbUrl = safeUrl(item.thumbnailUrl);
  if (thumbUrl) { thumb.src = thumbUrl; thumb.loading = 'lazy'; } else thumb.removeAttribute('src');
  element.querySelector('.job-title').textContent = item.title || item.url;
  element.querySelector('.job-format').textContent =
    [item.folder ? `📁 ${item.folder}` : null, describeOptions(item.options), item.fileSize ? formatBytes(item.fileSize) : null]
      .filter(Boolean).join(' · ');

  const status = element.querySelector('.history-status');
  const when = formatDate(item.finishedAt);
  if (failed) status.textContent = `${when} · Échec : ${item.error || 'erreur inconnue'}`;
  else if (!item.fileExists) status.textContent = `${when} · Fichier déplacé ou supprimé`;
  else status.textContent = `${when} · ${item.fileName}`;

  const save = element.querySelector('.save');
  save.hidden = !item.fileExists;
  if (item.fileExists) save.href = `/api/history/${encodeURIComponent(item.id)}/file`;

  const redo = element.querySelector('.redo');
  redo.addEventListener('click', async () => {
    redo.disabled = true;
    const response = await postJson('/api/jobs', {
      url: item.url,
      playlistItem: item.playlistItem,
      title: item.title,
      thumbnailUrl: item.thumbnailUrl,
      options: item.options,
    });
    if (response.ok) {
      const job = await response.json();
      if (!jobElements.has(job.id)) renderJob(job);
      showTab('jobs');
    }
    redo.disabled = false;
  });

  element.querySelector('.remove').addEventListener('click', async () => {
    const response = await fetch(`/api/history/${encodeURIComponent(item.id)}`, { method: 'DELETE' });
    if (response.ok || response.status === 404) {
      element.remove();
      if ($('history').children.length === 0) loadHistory();
    }
  });
  return element;
}

function formatDate(iso) {
  if (!iso) return '';
  const date = new Date(iso);
  const today = new Date();
  const time = date.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit' });
  if (date.toDateString() === today.toDateString()) return `Aujourd'hui ${time}`;
  const yesterday = new Date(today);
  yesterday.setDate(today.getDate() - 1);
  if (date.toDateString() === yesterday.toDateString()) return `Hier ${time}`;
  return `${date.toLocaleDateString('fr-FR', { day: 'numeric', month: 'short', year: 'numeric' })} ${time}`;
}

/* ---------- Utilitaires ---------- */

function option(value, label) {
  const element = document.createElement('option');
  element.value = value;
  element.textContent = label;
  return element;
}

function heightLabel(h) {
  const names = { 4320: '8K (4320p)', 2160: '4K (2160p)', 1440: '1440p (2K)' };
  return names[h] || `${h}p`;
}

function formatDuration(seconds) {
  if (seconds == null) return null;
  const s = Math.round(seconds);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const rest = String(s % 60).padStart(2, '0');
  return h ? `${h}:${String(m).padStart(2, '0')}:${rest}` : `${m}:${rest}`;
}

function formatBytes(bytes) {
  const units = ['o', 'Ko', 'Mo', 'Go'];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) { value /= 1024; unit++; }
  return `${value.toFixed(value < 10 && unit ? 1 : 0)} ${units[unit]}`;
}

function safeUrl(url) {
  return typeof url === 'string' && /^https?:\/\//.test(url) ? url : '';
}
