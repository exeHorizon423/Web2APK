package com.example.engine

data class HtmlTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val defaultAppName: String,
    val html: String,
)

object HtmlTemplates {
    val all = listOf(
        HtmlTemplate(
            id = "pulse_counter",
            title = "Pulse Counter",
            subtitle = "Interactive counter + localStorage",
            defaultAppName = "Pulse Counter",
            html = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
  <title>Pulse Counter</title>
  <style>
    :root {
      color-scheme: dark;
      --bg: #0b0f14;
      --card: #131a22;
      --accent: #10b981;
      --text: #f8fafc;
      --muted: #94a3b8;
    }
    * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
    body {
      margin: 0; min-height: 100vh; background: var(--bg); color: var(--text);
      display: flex; align-items: center; justify-content: center; padding: 24px;
    }
    .card {
      width: 100%; max-width: 380px; background: var(--card);
      border: 1px solid rgba(255,255,255,0.08); border-radius: 24px;
      padding: 32px 24px; text-align: center;
      box-shadow: 0 24px 48px rgba(0,0,0,0.45);
    }
    .badge {
      display: inline-block; padding: 6px 12px; border-radius: 999px;
      background: rgba(16,185,129,0.14); color: var(--accent);
      font-size: 12px; font-weight: 700; letter-spacing: 0.08em;
    }
    .count { font-size: 72px; font-weight: 800; margin: 24px 0; line-height: 1; }
    .row { display: flex; gap: 12px; }
    button {
      flex: 1; border: none; border-radius: 16px; padding: 16px;
      font-size: 18px; font-weight: 700; cursor: pointer; transition: transform .1s;
    }
    button:active { transform: scale(0.96); }
    .btn-primary { background: var(--accent); color: #052e16; }
    .btn-ghost { background: rgba(255,255,255,0.07); color: var(--text); }
    .hint { color: var(--muted); font-size: 13px; margin-top: 20px; }
  </style>
</head>
<body>
  <div class="card">
    <div class="badge">HTML5 NATIVE APK</div>
    <div class="count" id="count">0</div>
    <div class="row">
      <button class="btn-ghost" onclick="update(-1)">-1</button>
      <button class="btn-primary" onclick="update(1)">+1 Tap</button>
    </div>
    <button class="btn-ghost" style="width:100%;margin-top:12px;font-size:14px" onclick="resetCount()">Reset</button>
    <div class="hint">Saved automatically in localStorage</div>
  </div>
  <script>
    let n = Number(localStorage.getItem('pulse_count') || 0);
    const el = document.getElementById('count');
    const render = () => { el.textContent = n; localStorage.setItem('pulse_count', n); };
    function update(delta) { n += delta; render(); }
    function resetCount() { n = 0; render(); }
    render();
  </script>
</body>
</html>
            """.trimIndent(),
        ),
        HtmlTemplate(
            id = "focus_timer",
            title = "Focus Timer",
            subtitle = "25-min Pomodoro timer",
            defaultAppName = "Focus Timer",
            html = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Focus Timer</title>
  <style>
    * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
    body {
      margin: 0; min-height: 100vh; background: #090d16; color: #f8fafc;
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      padding: 24px; text-align: center;
    }
    .ring {
      width: 220px; height: 220px; border-radius: 50%;
      border: 8px solid #1e293b; border-top-color: #06b6d4;
      display: flex; align-items: center; justify-content: center;
      font-size: 46px; font-weight: 800; font-variant-numeric: tabular-nums;
      margin-bottom: 28px;
    }
    .actions { display: flex; gap: 12px; width: 100%; max-width: 300px; }
    button {
      flex: 1; border: none; border-radius: 14px; padding: 14px 18px;
      font-size: 16px; font-weight: 700; cursor: pointer;
    }
    .start { background: #06b6d4; color: #042f2e; }
    .reset { background: #1e293b; color: #e2e8f0; }
  </style>
</head>
<body>
  <h2 style="margin:0 0 24px;color:#94a3b8;font-size:15px;letter-spacing:2px;">DEEP FOCUS</h2>
  <div class="ring" id="clock">25:00</div>
  <div class="actions">
    <button class="start" id="toggle" onclick="toggleTimer()">Start</button>
    <button class="reset" onclick="resetTimer()">Reset</button>
  </div>
  <script>
    let seconds = 25 * 60, timer = null;
    const clock = document.getElementById('clock');
    const toggle = document.getElementById('toggle');
    function draw() {
      const m = String(Math.floor(seconds / 60)).padStart(2, '0');
      const s = String(seconds % 60).padStart(2, '0');
      clock.textContent = m + ':' + s;
    }
    function toggleTimer() {
      if (timer) { clearInterval(timer); timer = null; toggle.textContent = 'Resume'; return; }
      toggle.textContent = 'Pause';
      timer = setInterval(() => {
        if (seconds > 0) { seconds--; draw(); }
        else { clearInterval(timer); timer = null; alert('Focus session complete!'); }
      }, 1000);
    }
    function resetTimer() {
      clearInterval(timer); timer = null; seconds = 25 * 60;
      toggle.textContent = 'Start'; draw();
    }
  </script>
</body>
</html>
            """.trimIndent(),
        ),
        HtmlTemplate(
            id = "canvas_arcade",
            title = "Neon Catcher",
            subtitle = "Touch HTML5 Canvas game",
            defaultAppName = "Neon Catcher",
            html = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no" />
  <title>Neon Catcher</title>
  <style>
    html, body { margin: 0; padding: 0; overflow: hidden; background: #070b12; touch-action: none; font-family: system-ui; }
    canvas { display: block; width: 100vw; height: 100vh; }
    #hud { position: fixed; top: 16px; left: 16px; right: 16px; display: flex; justify-content: space-between; color: #f8fafc; font-weight: 700; pointer-events: none; }
  </style>
</head>
<body>
  <div id="hud"><span>Score: <b id="score">0</b></span><span>Best: <b id="best">0</b></span></div>
  <canvas id="c"></canvas>
  <script>
    const c = document.getElementById('c'), ctx = c.getContext('2d');
    let w, h, px = 0.5, score = 0, best = Number(localStorage.getItem('nc_best') || 0);
    document.getElementById('best').textContent = best;
    const resize = () => { w = c.width = innerWidth; h = c.height = innerHeight; };
    addEventListener('resize', resize); resize();
    const move = e => { const x = e.touches ? e.touches[0].clientX : e.clientX; px = x / w; };
    addEventListener('touchmove', move); addEventListener('mousemove', move);
    const orbs = Array.from({length: 5}, () => ({ x: Math.random(), y: -Math.random(), v: 0.004 + Math.random()*0.004 }));
    function loop() {
      ctx.fillStyle = 'rgba(7,11,18,0.28)'; ctx.fillRect(0, 0, w, h);
      const pw = 96, py = h - 72, pcx = Math.max(pw/2, Math.min(w - pw/2, px * w));
      ctx.fillStyle = '#10b981'; ctx.beginPath(); ctx.roundRect(pcx - pw/2, py, pw, 16, 8); ctx.fill();
      for (const o of orbs) {
        o.y += o.v;
        const ox = o.x * w, oy = o.y * h;
        ctx.fillStyle = '#06b6d4'; ctx.beginPath(); ctx.arc(ox, oy, 11, 0, Math.PI*2); ctx.fill();
        if (oy >= py - 10 && oy <= py + 20 && Math.abs(ox - pcx) < pw/2 + 8) {
          score++; if (score > best) { best = score; localStorage.setItem('nc_best', best); }
          document.getElementById('score').textContent = score;
          document.getElementById('best').textContent = best;
          o.y = -0.05; o.x = Math.random();
        } else if (oy > h + 20) {
          score = 0; document.getElementById('score').textContent = 0;
          o.y = -0.05; o.x = Math.random();
        }
      }
      requestAnimationFrame(loop);
    }
    loop();
  </script>
</body>
</html>
            """.trimIndent(),
        ),
        HtmlTemplate(
            id = "blank_html",
            title = "Blank HTML5",
            subtitle = "Clean starter index.html",
            defaultAppName = "My HTML App",
            html = """
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>My HTML App</title>
  <style>
    body {
      margin: 0; font-family: system-ui, sans-serif;
      background: #0f172a; color: #f8fafc;
      display: grid; place-items: center; min-height: 100vh; padding: 24px;
    }
    main { text-align: center; max-width: 420px; }
    h1 { color: #10b981; margin-bottom: 8px; }
    p { color: #94a3b8; line-height: 1.5; }
  </style>
</head>
<body>
  <main>
    <h1>Hello from index.html</h1>
    <p>Edit this HTML or import your own index.html file to compile a real Android APK without a PC.</p>
  </main>
</body>
</html>
            """.trimIndent(),
        ),
    )
}
