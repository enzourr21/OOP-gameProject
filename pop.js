const GREEK = ['Mono', 'Di', 'Tri', 'Tetra', 'Penta', 'Hexa', 'Hepta', 'Octa', 'Nona', 'Deca'];

const ROMAN_MAP = [
    [100, 'C'], [90, 'XC'], [50, 'L'], [40, 'XL'],
    [10, 'X'], [9, 'IX'], [5, 'V'], [4, 'IV'], [1, 'I']
];
function toRoman(n) {
    let r = '';
    for (const [v, s] of ROMAN_MAP) { while (n >= v) { r += s; n -= v; } }
    return r;
}

const DICE_DOTS = {
    1: [[1, 1]],
    2: [[0, 0], [2, 2]],
    3: [[0, 0], [1, 1], [2, 2]],
    4: [[0, 0], [0, 2], [2, 0], [2, 2]],
    5: [[0, 0], [0, 2], [1, 1], [2, 0], [2, 2]],
    6: [[0, 0], [0, 2], [1, 0], [1, 2], [2, 0], [2, 2]]
};

const INT_COLORS = ['#3cb54a', '#c0392b', '#1a7abf', '#8e6bbf'];
const DICE_COLOR = '#2196f3';
const ROMAN_COLOR = '#e07820';
const GREEK_COLOR = '#17a589';
const BAD_COLOR = '#e74c3c';
const MYST_COLOR = '#9b59b6';

const LEVELS = {
    easy: { label: 'Easy', color: 'var(--green)', scoreBase: 14, mult: 1, tiles: 4, time: 70, clearBonus: 6, clearPts: 80 },
    medium: { label: 'Medium', color: 'var(--orange)', scoreBase: 16, mult: 1.5, tiles: 5, time: 60, clearBonus: 4, clearPts: 120 },
    hard: { label: 'Hard', color: 'var(--red)', scoreBase: 24, mult: 2, tiles: 6, time: 55, clearBonus: 2.5, clearPts: 180 },
    extreme: { label: 'Extreme', color: 'var(--purple)', scoreBase: 35, mult: 3, tiles: 6, time: 50, clearBonus: 2, clearPts: 280 }
};

const MYSTERIES = [
    { desc: '+10 seconds!', fn: () => { timeLeft = Math.min(timeLeft + 10, 999); refreshTimer(); } },
    { desc: '+15 seconds!', fn: () => { timeLeft = Math.min(timeLeft + 15, 999); refreshTimer(); } },
    { desc: '2× score for 8s!', fn: () => activateBuff('2x', 8000) },
    { desc: '3× score for 5s!', fn: () => activateBuff('3x', 5000) },
    { desc: 'Timer frozen 5s!', fn: () => activateBuff('pause', 5000) },
    { desc: '+25 bonus pts!', fn: () => { score += 25; refreshScore(); } },
    { desc: '+50 bonus pts!', fn: () => { score += 50; refreshScore(); } },
    { desc: 'Fresh board!', fn: () => { setTimeout(generateBoard, 150); } },
];

// ─── STATE ──────────────────────────────────────────────
let score, timeLeft, tiles, paused, streak, buffs, timerID, boardCount;
let boardW, boardH;

// ─── HELPERS ────────────────────────────────────────────
function getDiff() {
    if (score < 3000) return 'easy';
    if (score < 9000) return 'medium';
    if (score < 20000) return 'hard';
    return 'extreme';
}

function getBoardConfig() {
    const d = getDiff();
    const bc = boardCount;
    let badCount = 0, mystCount = 0, vtypes = [];

    if (d === 'easy') {
        vtypes = ['integer'];
        if (Math.random() < 0.25) vtypes.push('dice');
        if (bc > 0 && bc % 3 === 0) badCount = 1;
        if (bc > 0 && bc % 8 === 0) mystCount = 1;

    } else if (d === 'medium') {
        vtypes = ['integer', 'dice'];
        const ex = Math.random() < 0.4 ? (Math.random() < .5 ? 'roman' : 'greek') : null;
        if (ex) vtypes.push(ex);
        badCount = vtypes.includes('roman') ? 1 : 0;
        if (bc > 0 && bc % 10 === 0) mystCount = 1;

    } else if (d === 'hard') {
        vtypes = ['integer', 'dice', ['roman', 'greek'][Math.random() < .5 ? 0 : 1]];
        if (Math.random() < 0.3) vtypes = [...new Set([...vtypes, 'greek'])];
        badCount = 1 + (Math.random() < .3 ? 1 : 0);
        if (bc > 0 && bc % 12 === 0) mystCount = 1;

    } else {
        vtypes = ['integer', 'dice', 'roman', 'greek'];
        badCount = 2 + (Math.random() < .5 ? 1 : 0);
        if (bc > 0 && bc % 15 === 0) mystCount = 1;
    }
    return { d, vtypes, badCount, mystCount };
}

function pickType(arr) { return arr[Math.floor(Math.random() * arr.length)]; }

// Scatter tiles using best-of-N random placement
function scatterPositions(count) {
    const HEX = 62, PAD = 66;
    const w = boardW, h = boardH;
    const pts = [];
    for (let i = 0; i < count; i++) {
        let best = null, bestD = 0;
        for (let a = 0; a < 260; a++) {
            const x = PAD + Math.random() * (w - PAD * 2);
            const y = PAD + Math.random() * (h - PAD * 2);
            let minD = pts.length === 0 ? 999 : Infinity;
            for (const p of pts) {
                const dx = p.x - x, dy = p.y - y;
                minD = Math.min(minD, Math.sqrt(dx * dx + dy * dy));
            }
            if (minD > bestD) { bestD = minD; best = { x, y }; }
            if (minD > HEX * 2.1) break;
        }
        pts.push(best);
    }
    return pts;
}

// ─── BOARD GENERATION ───────────────────────────────────
function generateBoard() {
    const { d, vtypes, badCount, mystCount } = getBoardConfig();
    boardCount++;

    const boardEl = document.getElementById('board');
    const rect = boardEl.getBoundingClientRect();
    boardW = rect.width || 360;
    boardH = rect.height || 460;
    boardEl.innerHTML = '';
    tiles = [];

    const cfg = LEVELS[d];
    const sortableN = Math.max(2, cfg.tiles - badCount - mystCount);
    const usedNums = new Set();

    for (let i = 0; i < sortableN; i++) {
        const vtype = pickType(vtypes);
        let val, display, color, size = '';

        if (vtype === 'dice') {
            do { val = Math.ceil(Math.random() * 6); } while (usedNums.has(val));
            usedNums.add(val);
            display = null; color = DICE_COLOR;

        } else if (vtype === 'roman') {
            do { val = Math.floor(Math.random() * 100) + 1; } while (usedNums.has(val));
            usedNums.add(val);
            const r = toRoman(val);
            display = r; color = ROMAN_COLOR;
            size = r.length > 4 ? 'sm' : r.length > 2 ? 'md' : '';

        } else if (vtype === 'greek') {
            do { val = Math.floor(Math.random() * 10) + 1; } while (usedNums.has(val));
            usedNums.add(val);
            display = GREEK[val - 1]; color = GREEK_COLOR; size = 'md';

        } else {
            const neg = (d === 'hard' && Math.random() < .25) || (d === 'extreme' && Math.random() < .35);
            do { val = neg ? -(Math.floor(Math.random() * 99) + 1) : Math.floor(Math.random() * 97) + 3; }
            while (usedNums.has(val));
            usedNums.add(val);
            display = String(val);
            color = INT_COLORS[Math.abs(val) % INT_COLORS.length];
            size = String(Math.abs(val)).length > 2 ? 'sm' : '';
        }
        tiles.push({ type: vtype, val, display, color, size, gone: false });
    }

    for (let i = 0; i < badCount; i++) tiles.push({ type: 'bad', val: null, gone: false });
    for (let i = 0; i < mystCount; i++) tiles.push({ type: 'mystery', val: null, gone: false });

    // shuffle
    tiles.sort(() => Math.random() - .5);

    const positions = scatterPositions(tiles.length);
    streak = 0;
    updateDiffBadge(d);

    tiles.forEach((tile, idx) => {
        const pos = positions[idx];
        const wrap = document.createElement('div');
        wrap.className = 'hw';
        wrap.id = 'hw' + idx;
        wrap.style.left = pos.x + 'px';
        wrap.style.top = pos.y + 'px';

        const hex = document.createElement('div');
        hex.className = 'hex';
        hex.style.background = tileBg(tile);
        hex.innerHTML = tileHTML(tile);
        hex.addEventListener('click', () => tapTile(idx));

        wrap.appendChild(hex);
        boardEl.appendChild(wrap);
    });
}

function tileBg(tile) {
    if (tile.type === 'bad') return BAD_COLOR;
    if (tile.type === 'mystery') return MYST_COLOR;
    return tile.color;
}

function tileHTML(tile) {
    if (tile.type === 'bad') return '<span class="tile-icon">!</span>';
    if (tile.type === 'mystery') return '<span class="tile-icon">?</span>';
    if (tile.type === 'dice') {
        const dots = DICE_DOTS[tile.val];
        let cells = '';
        for (let r = 0; r < 3; r++)
            for (let c = 0; c < 3; c++) {
                const on = dots.some(d => d[0] === r && d[1] === c);
                cells += `<div class="dot${on ? '' : ' off'}"></div>`;
            }
        return `<div class="dice-grid">${cells}</div>`;
    }
    return `<span class="tile-num ${tile.size}">${tile.display}</span>`;
}

// ─── TAP LOGIC ──────────────────────────────────────────
function sortable() {
    return tiles.filter(t => t.val !== null && !t.gone).sort((a, b) => a.val - b.val);
}

function vanish(idx) {
    tiles[idx].gone = true;
    const wrap = document.getElementById('hw' + idx);
    if (wrap) { wrap.classList.add('vanish'); wrap.style.pointerEvents = 'none'; }
}

function tapTile(idx) {
    if (paused) return;
    const tile = tiles[idx];
    if (!tile || tile.gone) return;
    const wrap = document.getElementById('hw' + idx);
    const hex = wrap ? wrap.querySelector('.hex') : null;
    const d = getDiff();

    // ── BAD TILE ──
    if (tile.type === 'bad') {
        const pen = d === 'extreme' ? 12 : d === 'hard' ? 10 : 8;
        timeLeft = Math.max(0, timeLeft - pen);
        refreshTimer();
        toast(`-${pen}s ouch!`, 'bad');
        vanish(idx);
        streak = 0;
        return;
    }

    // ── MYSTERY TILE ──
    if (tile.type === 'mystery') {
        const m = MYSTERIES[Math.floor(Math.random() * MYSTERIES.length)];
        m.fn();
        toast(m.desc, 'mystery');
        vanish(idx);
        refreshScore();
        return;
    }

    // ── SORTABLE TILE ──
    const sorted = sortable();
    if (!sorted.length) return;

    if (tile === sorted[0]) {
        // ✓ Correct!
        streak++;
        const cfg = LEVELS[d];
        const mult = buffs['3x'] ? 3 : buffs['2x'] ? 2 : 1;
        const strk = streak > 2 ? (streak - 2) * 4 : 0;
        const pts = Math.round(cfg.scoreBase * cfg.mult * mult) + strk;
        score += pts;
        refreshScore();
        toast(streak >= 3 ? `×${streak} streak! +${pts}` : `+${pts}`, 'good');
        vanish(idx);
        if (streak >= 3) flashStreak(`×${streak}!`);

        // board cleared?
        if (sortable().length === 0) {
            const cfg2 = LEVELS[getDiff()];
            const bonusPts = cfg2.clearPts;
            const bonusT = cfg2.clearBonus;
            score += bonusPts;
            timeLeft = Math.min(timeLeft + bonusT, 999);
            refreshScore();
            refreshTimer();
            toast(`Board clear! +${bonusPts}pts +${bonusT}s`, 'good');
            setTimeout(generateBoard, 500);
        }
    } else {
        // ✗ Wrong order
        streak = 0;
        const pen = d === 'extreme' ? 5 : d === 'hard' ? 4 : 3;
        timeLeft = Math.max(0, timeLeft - pen);
        refreshTimer();
        toast(`-${pen}s wrong order`, 'bad');
        if (hex) {
            hex.classList.remove('shake');
            void hex.offsetWidth; // reflow to restart animation
            hex.classList.add('shake');
            setTimeout(() => hex.classList.remove('shake'), 400);
        }
    }
}

// ─── HUD REFRESH ────────────────────────────────────────
function refreshTimer() {
    const el = document.getElementById('timer');
    const t = Math.max(0, timeLeft);
    const m = String(Math.floor(t / 60)).padStart(2, '0');
    const s = String(t % 60).padStart(2, '0');
    el.textContent = `${m}:${s}`;
    el.classList.toggle('danger', timeLeft <= 10);
}
function refreshScore() {
    document.getElementById('score-val').textContent = score;
}
function updateDiffBadge(d) {
    const el = document.getElementById('diff-badge');
    el.textContent = LEVELS[d].label;
    el.style.background = LEVELS[d].color;
}

// ─── BUFFS ──────────────────────────────────────────────
function activateBuff(type, ms) {
    buffs[type] = true;
    const area = document.getElementById('buff-area');
    const tag = document.createElement('span');
    tag.className = 'buff-tag buff-' + type;
    tag.id = 'buff-' + type;
    tag.textContent = type === 'pause' ? '⏸' : type;
    area.appendChild(tag);
    setTimeout(() => {
        delete buffs[type];
        const el = document.getElementById('buff-' + type);
        if (el) el.remove();
    }, ms);
}

// ─── TOAST / STREAK ─────────────────────────────────────
let toastTimer;
function toast(msg, type) {
    const el = document.getElementById('toast');
    el.textContent = msg;
    el.className = 'show ' + type;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => el.classList.remove('show'), 1600);
}

let streakTimer;
function flashStreak(msg) {
    const el = document.getElementById('streak-flash');
    el.textContent = msg;
    el.classList.add('show');
    clearTimeout(streakTimer);
    streakTimer = setTimeout(() => el.classList.remove('show'), 900);
}

function showHelp() { toast('Tap smallest → largest!', 'mystery'); }

// ─── PAUSE ──────────────────────────────────────────────
function togglePause() {
    paused = !paused;
    document.getElementById('overlay-pause').classList.toggle('active', paused);
    document.getElementById('btn-pause').textContent = paused ? '▶' : '⏸';
}

// ─── TICK ───────────────────────────────────────────────
function tick() {
    if (paused || buffs['pause']) return;
    timeLeft--;
    refreshTimer();
    if (timeLeft <= 0) endGame();
}

// ─── GAME FLOW ──────────────────────────────────────────
function startGame() {
    clearInterval(timerID);
    score = 0; timeLeft = 70; paused = false; streak = 0;
    buffs = {}; boardCount = 0;

    document.getElementById('overlay-pause').classList.remove('active');
    document.getElementById('btn-pause').textContent = '⏸';
    document.getElementById('buff-area').innerHTML = '';

    refreshScore();
    refreshTimer();
    showScreen('game');

    // measure board after paint
    setTimeout(() => {
        const boardEl = document.getElementById('board');
        const rect = boardEl.getBoundingClientRect();
        boardW = rect.width || 360;
        boardH = rect.height || 460;
        generateBoard();
    }, 50);

    timerID = setInterval(tick, 1000);
}

function endGame() {
    clearInterval(timerID);
    showScreen('end');
    document.getElementById('end-score').textContent = score;

    const msgs = ['Keep going — reach Medium!', 'Nice run! Push for Hard!', 'Reached Hard! Chase Extreme!', 'EXTREME reached! Legendary!'];
    const titles = ["Time's Up!", "Nice Run!", "Impressive!", "EXTREME!"];
    const idx = score < 3000 ? 0 : score < 9000 ? 1 : score < 20000 ? 2 : 3;
    document.getElementById('end-title').textContent = titles[idx];
    document.getElementById('end-sub').textContent = msgs[idx];

    const pct = Math.min(100, score / 200);
    const colors = ['#3cb54a', '#e07820', '#e74c3c', '#9b59b6'];
    const fill = document.getElementById('diff-bar-fill');
    fill.style.width = pct + '%';
    fill.style.background = colors[idx];
}

function exitToMenu() {
    clearInterval(timerID);
    paused = false;
    document.getElementById('overlay-pause').classList.remove('active');
    showScreen('start');
}

function goMenu() { showScreen('start'); }

function showScreen(name) {
    document.getElementById('screen-start').classList.remove('active');
    document.getElementById('screen-end').classList.remove('active');
    document.getElementById('screen-game').style.display = 'none';

    if (name === 'start') {
        document.getElementById('screen-start').classList.add('active');
        document.getElementById('screen-start').style.display = 'flex';
    } else if (name === 'game') {
        document.getElementById('screen-game').style.display = 'flex';
    } else if (name === 'end') {
        document.getElementById('screen-end').classList.add('active');
        document.getElementById('screen-end').style.display = 'flex';
    }
}