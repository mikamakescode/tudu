<script lang="ts">
  import { tr } from './i18n'
  import { chat } from './chat.svelte'
  import { forum } from './forum.svelte'

  let { on }: { on: 'rooms' | 'boards' } = $props()
</script>

<!-- Chat has two sides: quick chat rooms, and message boards with topics and replies. -->
<nav class="switch" aria-label={tr('Chat rooms or boards')}>
  <a href="#/chat" aria-current={on === 'rooms' ? 'page' : undefined}>
    {tr('Chat rooms')}{#if chat.unread}<span class="n" aria-label={tr('{unread} unread', { unread: chat.unread })}>{chat.unread}</span>{/if}
  </a>
  <a href="#/boards" aria-current={on === 'boards' ? 'page' : undefined}>
    {tr('Boards')}{#if forum.unread}<span class="n" aria-label={tr('{unread} with news', { unread: forum.unread })}>{forum.unread}</span>{/if}
  </a>
</nav>

<style>
  .switch {
    display: flex;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow: hidden;
    margin-bottom: 12px;
  }
  .switch a {
    flex: 1;
    text-align: center;
    padding: 7px 10px;
    font-size: 14px;
    color: var(--muted);
    text-decoration: none;
    display: inline-flex;
    justify-content: center;
    align-items: center;
    gap: 6px;
  }
  .switch a + a {
    border-left: 1px solid var(--border);
  }
  .switch a[aria-current='page'] {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
  .n {
    background: var(--pen);
    color: var(--on-pen);
    font-size: 11px;
    font-weight: 600;
    border-radius: 9px;
    padding: 0 6px;
  }
</style>
