'use strict';
const transport = $('.transport'), scrub = $('#scrub');
transport.innerHTML =
  btn('like','heart','Añadir a favoritos','','',21) +
  btn('back','skip-back','Anterior','','',22) +
  btn('toggle','play','Reproducir','','',27) +
  btn('next','skip-forward','Siguiente','','',22) +
  btn('shuffle','shuffle','Activar reproducción aleatoria','','',20);

const like = $('[data-act=like]'), shuffle = $('[data-act=shuffle]'), toggle = $('[data-act=toggle]');
let current, scrubbing = false;

function actionLabel(button, text) {
  button.title = text;
  button.setAttribute('aria-label', text);
}

function timecode(ms) {
  if (!(ms >= 3600000)) return fmt(ms);
  return Math.floor(ms / 3600000) + ':' + two(Math.floor(ms / 60000) % 60) + ':' + two(Math.floor(ms / 1000) % 60);
}

function showTime() {
  $('#elapsed').textContent = timecode(+scrub.value);
  scrub.setAttribute('aria-valuetext', timecode(+scrub.value) + ' de ' + timecode(current.duration));
  paintRange(scrub);
}

function refresh(data = {}) {
  const previous = current;
  current = data;
  if (!previous || previous.id !== data.id || previous.art !== data.art || previous.src !== data.src) {
    scrubbing = false;
    const art = data.id ? cover({...data, album:data.album || ''}) : '';
    $('#sleeve').innerHTML = art || I('audio-lines',28);
    $('.wash').innerHTML = art;
  }
  if (!previous || previous.accent !== data.accent || previous.theme !== data.theme || previous.skinId !== data.skinId) skin(data);
  const title = data.title || 'Ondia', artist = data.artist || (data.id ? 'Artista desconocido' : 'Abre tu biblioteca');
  if ($('#track-title').textContent !== title) $('#track-title').textContent = $('#track-title').title = title;
  if ($('#track-artist').textContent !== artist) $('#track-artist').textContent = $('#track-artist').title = artist;
  window.MixWheel?.accept(data.clock,data,data.nextTrack);
  if (!previous || previous.voice !== data.voice) {
    $('#open').innerHTML = I(data.voice ? 'mic' : 'arrow-up-right',21);
    $('#open').classList.toggle('live', !!data.voice);
    actionLabel($('#open'), data.voice ? 'DJ en antena · Abrir Ondia' : 'Abrir Ondia');
  }
  if (!previous || previous.playing !== data.playing) {
    toggle.innerHTML = I(data.playing ? 'pause' : 'play',27);
    actionLabel(toggle, data.playing ? 'Pausar' : 'Reproducir');
  }
  like.classList.toggle('favorite', !!data.liked);
  like.setAttribute('aria-pressed', !!data.liked);
  shuffle.setAttribute('aria-pressed', !!data.shuffle);
  actionLabel(like, data.liked ? 'Quitar de favoritos' : 'Añadir a favoritos');
  actionLabel(shuffle, data.shuffle ? 'Desactivar reproducción aleatoria' : 'Activar reproducción aleatoria');
  for (const button of transport.children) button.disabled = !data.id;
  scrub.disabled = !(Number.isFinite(data.duration)&&data.duration>0);
  if(scrub.disabled)scrubbing=false;
  if (!scrubbing) {
    scrub.max = scrub.disabled?1:data.duration;
    scrub.value = scrub.disabled?0:data.ms || 0;
    $('#total').textContent = scrub.disabled?'–:––':timecode(data.duration);
    showTime();
  }
}

function send(action, v) {
  return api.call('control', {action,v});
}
document.addEventListener('click', event => {
  const button = event.target.closest('button[data-act]');
  if (button && !button.disabled) send(button.dataset.act);
});
scrub.addEventListener('pointerdown', () => { scrubbing = true });
scrub.addEventListener('keydown', event => {
  const delta = {ArrowLeft:-5000,ArrowDown:-5000,ArrowRight:5000,ArrowUp:5000}[event.key];
  if (!delta) return;
  event.preventDefault();
  scrub.value = +scrub.value + delta;
  showTime();
  send('seek', +scrub.value);
});
scrub.addEventListener('input', showTime);
scrub.addEventListener('change', () => {
  scrubbing = false;
  send('seek', +scrub.value);
});
for (const event of ['pointerup','pointercancel','blur']) {
  window.addEventListener(event, () => { scrubbing = false });
}

matchMedia('(prefers-color-scheme:light)').addEventListener('change',()=>{
  if(current?.theme==='system')skin(current);
});
api.on('snapshot', refresh);
api.call('current').then(data => { if (!current) refresh(data) });
