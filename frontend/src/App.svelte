<script lang="ts">
  import { onMount } from 'svelte'
  import { store } from './lib/store.svelte'
  import { router } from './lib/router.svelte'
  import { logout } from './lib/api'
  import { today } from './lib/dates'
  import Login from './lib/Login.svelte'
  import TaskEditor from './lib/TaskEditor.svelte'
  import Today from './views/Today.svelte'
  import Inbox from './views/Inbox.svelte'
  import Week from './views/Week.svelte'
  import Projects from './views/Projects.svelte'
  import Project from './views/Project.svelte'

  const SYNC_MS = 30_000

  onMount(() => {
    store.refresh()
    // Keep devices in sync: pull on focus and every 30 seconds while visible.
    const onVisible = () => document.visibilityState === 'visible' && store.refresh()
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener('focus', onVisible)
    const timer = setInterval(onVisible, SYNC_MS)
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener('focus', onVisible)
      clearInterval(timer)
    }
  })

  const t = $derived(today())
  const counts = $derived({
    inbox: store.tasks.filter((x) => !x.done && !x.due_date && x.project_id == null).length,
    today: store.tasks.filter((x) => !x.done && x.due_date && x.due_date <= t).length,
  })

  const nav = [
    { key: 'inbox', href: '#/inbox', label: 'Inbox', icon: 'M4 13h4l2 3h4l2-3h4M5 5h14l1 8v6H4v-6z' },
    { key: 'today', href: '#/today', label: 'Today', icon: 'M12 3v2M12 19v2M5 12H3M21 12h-2M6.3 6.3 4.9 4.9M19.1 19.1l-1.4-1.4M6.3 17.7l-1.4 1.4M19.1 4.9l-1.4 1.4M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z' },
    { key: 'week', href: '#/week', label: 'Week', icon: 'M4 6h16v14H4zM4 10h16M9 3v4M15 3v4' },
    { key: 'projects', href: '#/projects', label: 'Projects', icon: 'M3 7h7l2 2h9v10H3z' },
  ] as const

  const active = $derived(router.route.name === 'project' ? 'projects' : router.route.name)

  async function doLogout() {
    await logout()
    store.loggedIn = false
    store.loaded = false
    store.tasks = []
    store.projects = []
  }
</script>

{#if !store.loggedIn}
  <Login />
{:else}
  <div class="shell">
    <aside class="side">
      <div class="brand"><img src="./icon.svg" alt="" width="28" height="28" /> TUDU</div>
      <nav>
        {#each nav as item (item.key)}
          <a href={item.href} class:active={active === item.key}>
            <svg viewBox="0 0 24 24" aria-hidden="true"><path d={item.icon} /></svg>
            <span class="label">{item.label}</span>
            {#if item.key === 'inbox' && counts.inbox}<span class="badge">{counts.inbox}</span>{/if}
            {#if item.key === 'today' && counts.today}<span class="badge">{counts.today}</span>{/if}
          </a>
        {/each}
      </nav>
      {#if store.projects.length}
        <div class="side-projects">
          <h3>Projects</h3>
          {#each store.projects as p (p.id)}
            <a
              href="#/projects/{p.id}"
              class:active={router.route.name === 'project' && router.route.id === p.id}
            >
              <span class="dot" style:background={p.color}></span>
              <span class="label">{p.name}</span>
              {#if p.task_count - p.done_count}<span class="badge">{p.task_count - p.done_count}</span>{/if}
            </a>
          {/each}
        </div>
      {/if}
      <button class="ghost small logout" onclick={doLogout}>Log out</button>
    </aside>

    <main class="main">
      {#if store.error}
        <div class="error-bar" role="alert">
          {store.error}
          <button class="ghost small" onclick={() => store.refresh()}>Retry</button>
        </div>
      {/if}
      {#if !store.loaded && !store.error}
        <p class="sub">Loading…</p>
      {:else if router.route.name === 'inbox'}
        <Inbox />
      {:else if router.route.name === 'week'}
        <Week start={router.route.start} />
      {:else if router.route.name === 'projects'}
        <Projects />
      {:else if router.route.name === 'project'}
        {#key router.route.id}<Project id={router.route.id} />{/key}
      {:else}
        <Today />
      {/if}
    </main>
  </div>
  <TaskEditor />
{/if}

<style>
  .shell {
    display: grid;
    grid-template-columns: 240px minmax(0, 1fr);
    min-height: 100dvh;
  }
  .side {
    position: sticky;
    top: 0;
    height: 100dvh;
    overflow-y: auto;
    padding: 18px 12px;
    border-right: 1px solid var(--border);
    background: var(--surface);
    display: flex;
    flex-direction: column;
    gap: 18px;
  }
  .brand {
    display: flex;
    align-items: center;
    gap: 10px;
    font-weight: 700;
    letter-spacing: 0.08em;
    padding: 0 8px;
  }
  nav,
  .side-projects {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .side-projects h3 {
    font-size: 12px;
    text-transform: uppercase;
    letter-spacing: 0.05em;
    color: var(--muted);
    margin: 0 10px 6px;
  }
  .side a {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 10px;
    border-radius: 8px;
    color: var(--text);
    text-decoration: none;
    font-size: 15px;
  }
  .side a:hover {
    background: var(--surface-2);
  }
  .side a.active {
    background: var(--accent-soft);
    color: var(--accent-strong);
    font-weight: 600;
  }
  .label {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  svg {
    width: 20px;
    height: 20px;
    fill: none;
    stroke: currentColor;
    stroke-width: 1.8;
    stroke-linecap: round;
    stroke-linejoin: round;
    flex: none;
  }
  .dot {
    width: 10px;
    height: 10px;
    border-radius: 50%;
    margin: 0 5px;
    flex: none;
  }
  .badge {
    font-size: 12px;
    color: var(--muted);
  }
  .logout {
    margin-top: auto;
    align-self: flex-start;
  }
  .main {
    padding: 28px 32px 60px;
    max-width: 1500px;
    width: 100%;
    box-sizing: border-box;
  }
  .error-bar {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 10px;
    padding: 10px 14px;
    margin-bottom: 16px;
    border-radius: 10px;
    background: var(--danger-soft);
    color: var(--danger);
  }

  /* Phone layout: navigation moves to a bottom bar. */
  @media (max-width: 720px) {
    .shell {
      grid-template-columns: 1fr;
    }
    .side {
      position: fixed;
      inset: auto 0 0 0;
      height: auto;
      padding: 6px 8px calc(6px + env(safe-area-inset-bottom));
      border-right: 0;
      border-top: 1px solid var(--border);
      flex-direction: row;
      z-index: 10;
    }
    .brand,
    .side-projects,
    .logout {
      display: none;
    }
    nav {
      flex-direction: row;
      width: 100%;
      justify-content: space-around;
    }
    .side a {
      flex-direction: column;
      gap: 2px;
      font-size: 11px;
      padding: 6px 10px;
      position: relative;
    }
    .side a .badge {
      position: absolute;
      top: 0;
      right: 4px;
      font-size: 10px;
      background: var(--accent);
      color: #fff;
      border-radius: 8px;
      padding: 0 5px;
    }
    .main {
      padding: 20px 16px 96px;
    }
  }
</style>
