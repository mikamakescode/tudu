<script lang="ts">
  import { tr } from '../i18n'
  import { TABS, tabs } from '../tabs.svelte'
  import TabPicture from '../TabPicture.svelte'
</script>

<div class="tabs">
  {#each TABS as t (t.key)}
    {@const always = t.key === 'today'}
    <label class:off={!tabs.on(t.key)}>
      <TabPicture tab={t.key} />
      <span class="name">{t.label}{#if always}<small>{tr('always on')}</small>{/if}</span>
      <input type="checkbox" role="switch" checked={tabs.on(t.key)} disabled={always} onchange={(e) => tabs.set(t.key, e.currentTarget.checked)} />
    </label>
  {/each}
</div>

<style>
  .tabs {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
    gap: 4px 24px;
    margin-top: 12px;
  }
  label {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 6px 0;
    cursor: pointer;
  }
  .name {
    flex: 1;
  }
  small {
    color: var(--muted);
    margin-left: 8px;
  }
  .off :global(.pic) {
    opacity: 0.4;
    filter: grayscale(1);
  }
  .off .name {
    color: var(--muted);
  }
  input {
    appearance: none;
    flex: none;
    width: 42px;
    height: 24px;
    margin: 0;
    border-radius: 12px;
    border: 1px solid var(--border-strong);
    background: var(--surface-2);
    cursor: pointer;
    position: relative;
    transition: background 0.15s;
  }
  input::after {
    content: '';
    position: absolute;
    top: 3px;
    left: 3px;
    width: 16px;
    height: 16px;
    border-radius: 50%;
    background: var(--muted);
    transition: transform 0.15s;
  }
  input:checked {
    background: var(--accent);
    border-color: var(--accent);
  }
  input:checked::after {
    background: var(--on-accent);
    transform: translateX(18px);
  }
  input:disabled {
    opacity: 0.45;
    cursor: default;
  }
  @media (prefers-reduced-motion: reduce) {
    input,
    input::after {
      transition: none;
    }
  }
</style>
