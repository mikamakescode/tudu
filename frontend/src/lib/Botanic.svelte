<script lang="ts">
  import type { Snippet } from 'svelte'

  /** The plant pages' look: a hand-drawn botanical frame behind the page, frosted paper panels, and a cat under the moon. */
  let { children }: { children: Snippet } = $props()
</script>

<div class="bg" aria-hidden="true"></div>
<div class="botanic">
  {@render children()}
  <footer class="night" aria-hidden="true">
    <svg class="moon" viewBox="0 0 40 40"><path d="M26 4a17 17 0 1 0 10 27A14 14 0 0 1 26 4z" /></svg>
    <span class="stars">✦ · ✧ · ✦</span>
    <svg class="cat" viewBox="0 0 120 112">
      <path d="M44 6 L52 26 Q60 22 68 26 L76 6 L82 30 Q88 42 82 54 Q96 66 96 86 Q96 104 84 108 L42 108 Q30 104 32 86 Q32 66 46 56 Q38 44 42 30 Z" />
      <path d="M90 104 Q114 104 112 84 Q110 70 100 72 Q96 74 100 78 Q106 84 102 92 Q98 98 86 98 Z" />
      <circle class="eye" cx="54" cy="40" r="2.4" /><circle class="eye" cx="70" cy="40" r="2.4" />
    </svg>
  </footer>
</div>

<style>
  /* Behind the page but above the dotted paper; on wide screens it starts right of the sidebar. */
  .bg {
    position: fixed;
    inset: 0 0 0 240px;
    z-index: 0;
    pointer-events: none;
    background: url('../assets/botanic/frame-wide.webp') center / cover no-repeat;
  }
  @media (max-width: 720px) {
    .bg {
      left: 0;
    }
  }
  @media (max-width: 900px) and (orientation: portrait), (max-width: 640px) {
    .bg {
      background-image: url('../assets/botanic/frame-tall.webp');
    }
  }
  :global(:root[data-theme='dark']) .bg {
    background:
      radial-gradient(ellipse 60% 55% at 50% 48%, rgb(14 20 17 / 0.96) 35%, rgb(14 20 17 / 0.55) 100%),
      url('../assets/botanic/foliage.webp') center / cover no-repeat;
    filter: saturate(0.85) brightness(0.8);
  }
  /* The Botanical look already draws this frame behind the whole app. */
  :global(:root[data-look='botanical']) .bg {
    display: none;
  }
  :global(:root[data-theme='analogue']) .bg {
    mix-blend-mode: multiply;
    opacity: 0.75;
    filter: sepia(0.45) contrast(1.05);
  }

  .botanic {
    --leaf: #4f7a45;
    --plum: #5b2d5e;
    --glass: color-mix(in srgb, var(--surface) 84%, transparent);
    max-width: 920px;
    margin: 0 auto;
    position: relative;
    z-index: 1;
  }
  :global(:root[data-theme='dark']) .botanic {
    --leaf: #8fbf7f;
    --plum: #d1a6d4;
    --glass: color-mix(in srgb, #141a16 82%, transparent);
  }
  :global(:root[data-theme='analogue']) .botanic {
    --leaf: #4d5a27;
    --plum: #5a2a2a;
    --glass: rgb(240 222 180 / 0.72);
  }

  /* Frosted paper panels, so text stays easy to read over the drawings. */
  .botanic :global(.panel),
  .botanic :global(section) {
    background: var(--glass);
    backdrop-filter: blur(3px);
    -webkit-backdrop-filter: blur(3px);
    border: 1px solid color-mix(in srgb, var(--border-strong) 70%, transparent);
    border-radius: 16px;
    padding: 16px 18px;
    margin-bottom: 16px;
    max-width: none;
    box-shadow: 0 6px 22px rgb(60 45 20 / 0.08);
  }
  :global(:root[data-theme='light']) .botanic :global(section) {
    background-image: linear-gradient(var(--glass), var(--glass)), url('../assets/botanic/paper.webp');
    background-size: auto, 256px 256px;
  }
  .botanic :global(h1) {
    color: var(--plum);
  }
  .botanic :global(section h2) {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 26px;
    color: var(--leaf);
    margin: 0 0 8px;
  }

  .night {
    display: flex;
    align-items: flex-end;
    justify-content: flex-end;
    gap: 10px;
    margin: 18px 4px 0;
    color: var(--text);
    opacity: 0.9;
  }
  .moon {
    width: 30px;
    height: 30px;
    fill: #d9b45a;
    margin-bottom: 40px;
  }
  .stars {
    color: #d9b45a;
    font-size: 12px;
    letter-spacing: 2px;
    margin-bottom: 52px;
  }
  .cat {
    width: 64px;
    height: 60px;
    fill: #1d1a22;
  }
  .cat .eye {
    fill: #e8c45a;
  }
  :global(:root[data-theme='dark']) .cat {
    fill: #05070a;
  }
</style>
