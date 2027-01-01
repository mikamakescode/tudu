<script lang="ts">
  import { tr } from './i18n'
  import { today } from './dates'
  /** The two halves of the Organizer tab. */
  let { on }: { on: 'home' | 'overhaul' } = $props()
</script>

<nav aria-label={tr('The home or its overhaul')}>
  <a href="#/organizer" aria-current={on === 'home' ? 'page' : undefined}>{tr('The home')}</a>
  <a href="#/organizer/overhaul" aria-current={on === 'overhaul' ? 'page' : undefined}>{tr('Overhaul {year}', { year: today().slice(0, 4) })}</a>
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
