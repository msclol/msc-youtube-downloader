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

let currentInfo = null;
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

async function analyze() {
  const url = $('url').value.trim();
  if (!url || $('analyze').disabled) return;
  $('analyze').disabled = true;
  $('analyze').textContent = 'Analyse…';
  $('info-error').hidden = true;
  try {
    const response = await fetch('/api/info', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ url }),
    });
    const body = await response.json();
    if (!response.ok) throw new Error(body.error || 'Lien impossible à lire');
    showPreview(body);
  } catch (error) {
    $('preview').hidden = true;
    $('info-error').textContent = error.message;
    $('info-error').hidden = false;
  } finally {
    $('analyze').disabled = false;
    $('analyze').textContent = 'Analyser';
  }
}

function showPreview(info) {
  currentInfo = info;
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
  $('preview').hidden = false;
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
  if (currentInfo && !currentInfo.videoCodecs.length) hints.push('Ce site n\'indique pas ses codecs : le meilleur disponible sera pris.');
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
  if (!currentInfo) return;
  const button = $('download');
  button.disabled = true;
  try {
    const response = await fetch('/api/jobs', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        url: currentInfo.webpageUrl || $('url').value.trim(),
        title: currentInfo.title,
        thumbnailUrl: currentInfo.thumbnailUrl,
        options: currentOptions(),
      }),
    });
    if (!response.ok) {
      const body = await response.json().catch(() => ({}));
      throw new Error(body.error || 'Impossible de lancer le téléchargement');
    }
    // Le flux en direct a souvent déjà affiché ce téléchargement, avec un état plus récent.
    const job = await response.json();
    if (!jobElements.has(job.id)) renderJob(job);
  } catch (error) {
    $('info-error').textContent = error.message;
    $('info-error').hidden = false;
  } finally {
    button.disabled = false;
  }
});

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
  element.querySelector('.job-format').textContent = describeOptions(job.options);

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
