// SPDX-License-Identifier: GPL-3.0-only
// El reproductor decide el orden, el reloj y el foco. Motion solo acompaña
// cambios confirmados en la cola y la alternancia manual del contador.
import { animateSequence } from 'motion/mini';

const reduce = window.matchMedia?.('(prefers-reduced-motion: reduce)');
let current, revision = 0;

function stop() {
  revision++;
  current?.animation.cancel();
  current?.restore();
}

function enabled(view) {
  return view?.isConnected && !document.hidden && !reduce?.matches &&
    typeof view.animate === 'function' && 'translate' in view.style;
}

function visible(row, area) {
  if (!row?.isConnected) return;
  const box = row.getBoundingClientRect();
  if (box.height && box.bottom > area.top && box.top < area.bottom) return box;
}

// Las filas suelen ser transparentes. Al cruzarse, la elegida debe tapar
// el texto de la otra sin perder el tinte de reproducción de su propia skin.
function foreground(row, view) {
  const style = getComputedStyle(row);
  const tint = style.backgroundColor, image = style.backgroundImage;
  const layer = { zIndex: '1' };
  if (style.position === 'static') layer.position = 'relative';
  if (tint.startsWith('rgba(') || tint.includes(' / ')) {
    let surface = view;
    while (surface && getComputedStyle(surface).backgroundColor === 'rgba(0, 0, 0, 0)') {
      surface = surface.parentElement;
    }
    layer.backgroundColor = surface ? getComputedStyle(surface).backgroundColor : 'var(--panel)';
    layer.backgroundImage = (image === 'none' ? '' : image + ',') + 'linear-gradient(' + tint + ',' + tint + ')';
  }
  const previous = {};
  for (const prop of Object.keys(layer)) previous[prop] = row.style[prop];
  Object.assign(row.style, layer);
  return () => Object.assign(row.style, previous);
}

function capture(view, from, to, rowAt) {
  const count = Math.abs(to - from);
  // No recorrer una cola larga ni medir elementos de otra página.
  if (!enabled(view) || !Number.isInteger(from) || !Number.isInteger(to) ||
      Math.min(from, to) < 0 || !count || count > 24) {
    stop();
    return null;
  }
  const area = view.getBoundingClientRect();
  const step = Math.sign(to - from);
  const rows = [];
  for (let i = from; i !== to + step; i += step) {
    const box = visible(rowAt(i), area);
    if (!box) break;
    // La primera fila es la que mueve el usuario. Las demás corren un puesto.
    rows.push({ dest: i === from ? to : i - step, top: box.top, height: box.height });
  }
  // Medir antes de cancelar permite continuar desde la posición visible al
  // pulsar varias veces seguidas, incluso si hay dos pistas con el mismo ID.
  stop();
  if (rows.length !== count + 1) return null;
  return { rows, revision, scroll: view.scrollTop, top: area.top, width: area.width };
}

function play(before, view, rowAt) {
  if (!before || before.revision !== revision || !enabled(view)) return false;
  const area = view.getBoundingClientRect();
  if (Math.abs(view.scrollTop - before.scroll) > 1 || Math.abs(area.top - before.top) > 1 ||
      Math.abs(area.width - before.width) > 1) return false;
  const sequence = [];
  const nodes = [];
  for (const { dest, top, height } of before.rows) {
    const row = rowAt(dest);
    const box = visible(row, area);
    if (!box || Math.abs(box.height - height) > 1 || row.style.translate) return false;
    const dy = top - box.top;
    if (Math.abs(dy) > area.height) return false;
    if (Math.abs(dy) < 0.5) continue;
    // En Winamp la lista se escala con la ventana. Usar sus píxeles locales.
    const delta = dy * (row.offsetHeight / box.height);
    nodes.push(row);
    sequence.push([row, { translate: [`0px ${delta}px`, '0px 0px'] },
      { at: 0, duration: 0.15, ease: [0.22, 0.8, 0.28, 1] }]);
  }
  if (!sequence.length) return false;
  revision++;
  const undoLayer = foreground(rowAt(before.rows[0].dest), view);
  const restore = () => {
    if (current?.restore !== restore) return;
    for (const row of nodes) row.style.removeProperty('translate');
    undoLayer();
    current = undefined;
  };
  // Motion agrupa lecturas y escrituras. No hay un bucle de JavaScript por frame.
  try {
    const animation = animateSequence(sequence);
    current = { animation, restore };
    animation.finished.then(restore, restore);
  } catch {
    // Un WebView con soporte parcial nunca debe interrumpir la confirmación.
    undoLayer();
    return false;
  }
  return true;
}

reduce?.addEventListener?.('change', stop);
document.addEventListener('visibilitychange', stop);
window.QueueMotion = Object.freeze({ capture, play, stop });

let counter;
function cancelCounter() {
  counter?.cancel();
  counter = undefined;
}

function changeCounter(button, remaining) {
  cancelCounter();
  if (!enabled(button)) return;
  const value = button.querySelector('#elapsed');
  if (!value) return;
  try {
    // Solo en el cambio de modo. El avance segundo a segundo es instantáneo.
    const motion = animateSequence([[value, {
      translate: [remaining ? '0 5px' : '0 -5px', '0 0'], opacity: [.62, 1],
    }, { duration: .16, ease: [.18, .75, .28, 1] }]]);
    counter = motion;
    const done = () => { if (counter === motion) cancelCounter(); };
    motion.finished.then(done, done);
  } catch {
    cancelCounter();
  }
}
reduce?.addEventListener?.('change', cancelCounter);
document.addEventListener('visibilitychange', cancelCounter);
window.PlayerMotion = Object.freeze({ changeCounter });
