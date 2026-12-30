<script lang="ts">
  import { tr } from './i18n'
  /** The two halves of the Goals tab. */
  let { on }: { on: 'goals' | 'habits' } = $props()
</script>

<nav aria-label={tr('Goals or habits')}>
  <a href="#/goals" aria-current={on === 'goals' ? 'page' : undefined}>{tr('Goals')}</a>
  <a href="#/habits" aria-current={on === 'habits' ? 'page' : undefined}>{tr('Habits')}</a>
</nav>

<style>
  nav {
    display: inline-flex;
    border: 1px solid var(--border-strong);
    border-radius: var(--radius);
    overflow: hidden;
    margin-bottom: 14px;
    background: var(--surface);
  }
  a {
    padding: 7px 18px;
    font-size: 15px;
    color: var(--muted);
    text-decoration: none;
  }
  a + a {
    border-left: 1px solid var(--border);
  }
  a[aria-current] {
    background: var(--accent);
    color: var(--on-accent);
    font-weight: 600;
  }
</style>
