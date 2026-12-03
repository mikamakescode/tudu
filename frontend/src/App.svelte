<script lang="ts">
  import { onMount } from 'svelte'
  import { store } from './lib/store.svelte'
  import { calendar } from './lib/calendar.svelte'
  import { router } from './lib/router.svelte'
  import { today } from './lib/dates'
  import Login from './lib/Login.svelte'
  import TaskEditor from './lib/TaskEditor.svelte'
  import TaskMenu from './lib/TaskMenu.svelte'
  import TimerBar from './lib/TimerBar.svelte'
  import { push } from './lib/push.svelte'
  import LabelView from './views/Label.svelte'
  import EventEditor from './lib/EventEditor.svelte'
  import Today from './views/Today.svelte'
  import Inbox from './views/Inbox.svelte'
  import Week from './views/Week.svelte'
  import Projects from './views/Projects.svelte'
  import Project from './views/Project.svelte'
  import Settings from './views/Settings.svelte'
  import Calendar from './views/Calendar.svelte'

  const SYNC_MS = 30_000

  onMount(() => {
    store.refresh()
    push.check()
    // Keep devices in sync: pull on focus and every 30 seconds while visible.
    const onVisible = () => {
      if (document.visibilityState !== 'visible') return
      store.refresh()
      calendar.refresh()
    }
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener('focus', onVisible)
    const timer = setInterval(onVisible, SYNC_MS)
    // Opened from a notification: show that task.
    const openTask = (id: unknown) => {
      if (typeof id === 'number') store.refresh().then(() => store.tasks.some((t) => t.id === id) && (store.editing = id))
    }
    const fromHash = new URLSearchParams(location.hash.split('?')[1] ?? '').get('task')
    if (fromHash) openTask(Number(fromHash))
    const onMessage = (e: MessageEvent) => e.data?.type === 'open-task' && openTask(e.data.task)
    navigator.serviceWorker?.addEventListener('message', onMessage)
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener('focus', onVisible)
      clearInterval(timer)
      navigator.serviceWorker?.removeEventListener('message', onMessage)
    }
  })

  // Find out whether a calendar is connected, once logged in.
  $effect(() => {
    if (store.loggedIn && !calendar.checked) calendar.checkStatus()
  })

  const t = $derived(today())
  const counts = $derived({
    inbox: store.top.filter((x) => !x.done && !x.due_date && x.project_id == null).length,
    today: store.top.filter((x) => !x.done && x.due_date && x.due_date <= t).length,
  })

  const nav = [
    { key: 'inbox', href: '#/inbox', label: 'Inbox', icon: 'M4 13h4l2 3h4l2-3h4M5 5h14l1 8v6H4v-6z' },
    { key: 'today', href: '#/today', label: 'Today', icon: 'M12 3v2M12 19v2M5 12H3M21 12h-2M6.3 6.3 4.9 4.9M19.1 19.1l-1.4-1.4M6.3 17.7l-1.4 1.4M19.1 4.9l-1.4 1.4M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z' },
    { key: 'week', href: '#/week', label: 'Week', icon: 'M4 6h16v14H4zM4 10h16M9 3v4M15 3v4' },
    { key: 'calendar', href: '#/calendar', label: 'Calendar', icon: 'M12 7v5l3 2M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z' },
    { key: 'projects', href: '#/projects', label: 'Projects', icon: 'M3 7h7l2 2h9v10H3z' },
  ] as const

  const active = $derived(
    router.route.name === 'project' || router.route.name === 'label' ? 'projects' : router.route.name,
  )
  const gear =
    'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z'
</script>

{#if !store.loggedIn}
  <Login />
{:else}
  <div class="shell">
    <aside class="side">
      <div class="brand">TUDU</div>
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
      {#if store.labels.length}
        <div class="side-projects">
          <h3>Labels</h3>
          {#each store.labels as l (l.id)}
            <a href="#/labels/{l.id}" class:active={router.route.name === 'label' && router.route.id === l.id}>
              <span class="hash" style:color={l.color}>#</span>
              <span class="label">{l.name}</span>
            </a>
          {/each}
        </div>
      {/if}
      <a href="#/settings" class="settings-link" class:active={active === 'settings'}>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d={gear} /></svg>
        <span class="label">Settings</span>
      </a>
    </aside>

    <main class="main" class:timing={!!store.timing}>
      <a href="#/settings" class="phone-settings" aria-label="Settings">
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d={gear} /></svg>
      </a>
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
      {:else if router.route.name === 'calendar'}
        <Calendar start={router.route.start} />
      {:else if router.route.name === 'projects'}
        <Projects />
      {:else if router.route.name === 'settings'}
        <Settings />
      {:else if router.route.name === 'project'}
        {#key router.route.id}<Project id={router.route.id} />{/key}
      {:else if router.route.name === 'label'}
        {#key router.route.id}<LabelView id={router.route.id} />{/key}
      {:else}
        <Today />
      {/if}
    </main>
  </div>
  <TaskEditor />
  <TaskMenu />
  <TimerBar />
  <EventEditor />
{/if}

<style>
  .shell {
    display: grid;
    grid-template-columns: 240px minmax(0, 1fr);
    min-height: 100dvh;
  }
  /* The planner's cover: dark navy with paper-coloured text. */
  .side {
    position: sticky;
    top: 0;
    height: 100dvh;
    overflow-y: auto;
    padding: 22px 14px 16px;
    background: var(--side);
    color: var(--side-text);
    display: flex;
    flex-direction: column;
    gap: 18px;
  }
  .brand {
    font-family: var(--font-head);
    font-weight: 700;
    font-size: 26px;
    letter-spacing: 0.02em;
    padding: 0 10px;
  }
  nav,
  .side-projects {
    display: flex;
    flex-direction: column;
    gap: 2px;
  }
  .side-projects h3 {
    font-family: var(--font-hand);
    font-weight: 600;
    font-size: 20px;
    color: var(--side-muted);
    margin: 0 10px 4px;
  }
  .side a {
    display: flex;
    align-items: center;
    gap: 10px;
    padding: 8px 10px;
    border-radius: 4px;
    color: var(--side-text);
    text-decoration: none;
    font-size: 15px;
  }
  .side a:hover {
    background: rgb(255 255 255 / 0.07);
  }
  .side a.active {
    background: var(--hl);
    color: var(--on-hl);
    font-weight: 600;
  }
  .side a.active .badge {
    color: var(--on-hl);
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
  .hash {
    width: 20px;
    text-align: center;
    font-weight: 700;
    flex: none;
  }
  .side a.active .hash {
    color: var(--on-hl) !important;
  }
  .badge {
    font-size: 12px;
    color: var(--side-muted);
  }
  .settings-link {
    margin-top: auto;
  }
  .phone-settings {
    display: none;
  }
  .main {
    padding: 32px 40px 60px;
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
    border-radius: var(--radius);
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
      flex-direction: row;
      z-index: 10;
    }
    .brand,
    .side-projects,
    .side a.settings-link {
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
      padding: 6px 8px;
      position: relative;
    }
    .side a .badge {
      position: absolute;
      top: 1px;
      right: 4px;
      font-size: 10px;
      background: var(--pen);
      color: #fff;
      border-radius: 8px;
      padding: 0 5px;
    }
    .side a.active .badge {
      color: #fff;
    }
    .main {
      padding: 20px 18px 96px;
      position: relative;
    }
    .main.timing {
      padding-bottom: 170px;
    }
    .phone-settings {
      display: grid;
      place-items: center;
      position: absolute;
      top: 18px;
      right: 14px;
      width: 40px;
      height: 40px;
      color: var(--muted);
      border-radius: 50%;
    }
  }
  /* Analogue: a leather cover with gilt lettering, and a ruled diary page. */
  :global(:root[data-theme='analogue']) .side {
    background-color: var(--side);
    /* Darker along the spine. */
    background-image:
      linear-gradient(90deg, rgb(0 0 0 / 0.4), transparent 18%, transparent 82%, rgb(0 0 0 / 0.3)),
      var(--leather);
    box-shadow:
      inset -5px 0 0 #2e1a0d,
      inset -7px 0 0 rgb(230 200 130 / 0.45),
      inset -9px 0 0 #2e1a0d,
      4px 0 14px rgb(60 35 10 / 0.35);
  }
  :global(:root[data-theme='analogue']) .brand {
    font-weight: 400;
    font-size: 30px;
    letter-spacing: 0.22em;
    text-shadow: 0 1px 0 rgb(0 0 0 / 0.5);
    border-bottom: 1px solid rgb(230 200 130 / 0.35);
    padding-bottom: 12px;
  }
  :global(:root[data-theme='analogue']) .side-projects h3 {
    font-family: var(--font-head);
    font-style: italic;
    font-size: 17px;
  }
  /* The page you're on is picked out in gilt, with a gold rule beside it. */
  :global(:root[data-theme='analogue']) .side a.active {
    background: none;
    color: #f0d68f;
    font-weight: 600;
    box-shadow: inset 3px 0 0 #c99d4e;
  }
  :global(:root[data-theme='analogue']) .side a.active .badge,
  :global(:root[data-theme='analogue']) .side a.active .hash {
    color: #f0d68f !important;
  }
  /* Witchy: a velvet night cover with a crescent moon over the name. */
  :global(:root[data-theme='witchy']) .side {
    background:
      radial-gradient(ellipse 120% 40% at 50% 0%, rgb(140 90 200 / 0.25), transparent 70%),
      var(--stars) 0 0 / 420px 420px,
      var(--side);
    box-shadow: inset -1px 0 0 rgb(200 160 240 / 0.25), 4px 0 24px rgb(0 0 0 / 0.5);
  }
  :global(:root[data-theme='witchy']) .brand {
    font-weight: 700;
    font-size: 36px;
    letter-spacing: 0.08em;
    text-shadow: 0 0 14px rgb(200 150 255 / 0.5);
    padding-bottom: 10px;
    border-bottom: 1px solid rgb(200 160 240 / 0.2);
    display: flex;
    align-items: center;
    gap: 10px;
  }
  :global(:root[data-theme='witchy']) .brand::after {
    content: '';
    width: 22px;
    height: 22px;
    border-radius: 50%;
    box-shadow: inset -6px 3px 0 0 #efe0b0;
    filter: drop-shadow(0 0 6px rgb(240 220 160 / 0.6));
    transform: rotate(-20deg);
  }
  :global(:root[data-theme='witchy']) .side-projects h3 {
    font-family: var(--font-hand);
    font-size: 16px;
  }
  :global(:root[data-theme='witchy']) .side a.active {
    background: linear-gradient(90deg, rgb(170 110 230 / 0.32), rgb(170 110 230 / 0.08));
    color: #f6ecff;
    box-shadow: inset 3px 0 0 #c99af0;
  }
  :global(:root[data-theme='witchy']) .side a.active .badge,
  :global(:root[data-theme='witchy']) .side a.active .hash {
    color: #f6ecff !important;
  }
  @media (max-width: 720px) {
    :global(:root[data-theme='witchy']) .side {
      box-shadow: inset 0 1px 0 rgb(200 160 240 / 0.3), 0 -4px 20px rgb(0 0 0 / 0.5);
    }
    :global(:root[data-theme='witchy']) .brand {
      display: none;
    }
    :global(:root[data-theme='witchy']) .side a.active {
      background: rgb(170 110 230 / 0.25);
      box-shadow: inset 0 -2px 0 #c99af0;
    }
  }
  @media (max-width: 720px) {
    :global(:root[data-theme='analogue']) .side {
      box-shadow:
        inset 0 3px 0 #2e1a0d,
        inset 0 4px 0 rgb(230 200 130 / 0.45),
        0 -4px 14px rgb(60 35 10 / 0.35);
    }
    :global(:root[data-theme='analogue']) .side a.active {
      box-shadow: inset 0 -2px 0 #c99d4e;
    }
  }
</style>
