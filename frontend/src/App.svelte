<script lang="ts">
  import { matchAccount, tr } from './lib/i18n'
  import { api } from './lib/api'
  import OopsBar from './lib/OopsBar.svelte'
  import EmojiText from './lib/EmojiText.svelte'
  import { onMount, untrack } from 'svelte'
  import { store } from './lib/store.svelte'
  import { calendar } from './lib/calendar.svelte'
  import { router } from './lib/router.svelte'
  import { today } from './lib/dates'
  import Login from './lib/Login.svelte'
  import TaskEditor from './lib/TaskEditor.svelte'
  import TaskMenu from './lib/TaskMenu.svelte'
  import SitScreen from './lib/SitScreen.svelte'
  import { sittings } from './lib/sitting.svelte'
  import TimerBar from './lib/TimerBar.svelte'
  import Toast from './lib/Toast.svelte'
  import EmojiSuggest from './lib/EmojiSuggest.svelte'
  import DragLayer from './lib/DragLayer.svelte'
  import { push } from './lib/push.svelte'
  import NotifyOffer from './lib/NotifyOffer.svelte'
  import LabelView from './views/Label.svelte'
  import EventEditor from './lib/EventEditor.svelte'
  import Today from './views/Today.svelte'
  import Evening from './views/Evening.svelte'
  import { evening } from './lib/evening.svelte'
  import Week from './views/Week.svelte'
  import Projects from './views/Projects.svelte'
  import Project from './views/Project.svelte'
  import Settings from './views/Settings.svelte'
  import Calendar from './views/Calendar.svelte'
  import Plants from './views/Plants.svelte'
  import PlantView from './views/Plant.svelte'
  import KitchenView from './views/Kitchen.svelte'
  import { kitchen } from './lib/kitchen.svelte'
  import CleaningView from './views/Cleaning.svelte'
  import { cleaning } from './lib/cleaning.svelte'
  import OrganizerView from './views/Organizer.svelte'
  import PlaceView from './views/Place.svelte'
  import OverhaulView from './views/Overhaul.svelte'
  import Prepare from './views/Prepare.svelte'
  import Goals from './views/Goals.svelte'
  import Habits from './views/Habits.svelte'
  import { habits } from './lib/habits.svelte'
  import Workouts from './views/Workouts.svelte'
  import WorkoutView from './views/Workout.svelte'
  import { workouts } from './lib/workouts.svelte'
  import GoalView from './views/Goal.svelte'
  import Journal from './views/Journal.svelte'
  import Notes from './views/Notes.svelte'
  import ProjectMark from './lib/ProjectMark.svelte'
  import { goals } from './lib/goals.svelte'
  import Gather from './views/Gather.svelte'
  import GatheringView from './views/Gathering.svelte'
  import Wishes from './views/Wishes.svelte'
  import WishListView from './views/WishList.svelte'
  import SharedWishListView from './views/SharedWishList.svelte'
  import { gather } from './lib/gather.svelte'
  import { chat } from './lib/chat.svelte'
  import Chat from './views/Chat.svelte'
  import Boards from './views/Boards.svelte'
  import { forum } from './lib/forum.svelte'
  import { tabs } from './lib/tabs.svelte'
  import TabPicture from './lib/TabPicture.svelte'
  import Mascot from './lib/Mascot.svelte'
  import Border from './lib/Border.svelte'
  import MoreTabs from './lib/MoreTabs.svelte'

  const SYNC_MS = 30_000

  onMount(() => {
    store.refresh()
    // Keep devices in sync: pull on focus and every 30 seconds while visible.
    const onVisible = () => {
      // Leaving the app: send deletes that are still waiting for Undo.
      if (document.visibilityState !== 'visible') return store.flushDeletes()
      store.refresh()
      calendar.refresh()
      tabs.refresh()
      evening.refresh()
      if (tabs.on('goals')) habits.refresh()
      if (tabs.on('workouts')) workouts.refresh()
      if (tabs.on('cleaning')) cleaning.refresh()
      if (tabs.on('kitchen')) kitchen.refresh()
      if (tabs.on('chat')) {
        chat.refresh()
        forum.refresh()
      }
    }
    document.addEventListener('visibilitychange', onVisible)
    window.addEventListener('focus', onVisible)
    const onHide = () => store.flushDeletes()
    window.addEventListener('pagehide', onHide)
    const timer = setInterval(onVisible, SYNC_MS)
    // Opened from a notification: show that task.
    const openTask = (id: unknown) => {
      if (typeof id === 'number') store.refresh().then(() => store.tasks.some((t) => t.id === id) && (store.editing = id))
    }
    const fromHash = new URLSearchParams(location.hash.split('?')[1] ?? '').get('task')
    if (fromHash) openTask(Number(fromHash))
    const onMessage = (e: MessageEvent) => {
      if (e.data?.type === 'open-task') openTask(e.data.task)
      if (e.data?.type === 'open-url' && typeof e.data.url === 'string') location.hash = e.data.url
    }
    navigator.serviceWorker?.addEventListener('message', onMessage)
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      window.removeEventListener('focus', onVisible)
      window.removeEventListener('pagehide', onHide)
      clearInterval(timer)
      navigator.serviceWorker?.removeEventListener('message', onMessage)
    }
  })

  // Notifications belong to whoever is logged in, so look again after each login.
  $effect(() => {
    if (store.loggedIn) push.check()
  })
  // The account keeps the language too; without a connection it's told next time.
  $effect(() => {
    if (store.loggedIn) api.me().then((me) => matchAccount(me.language, api.setLanguage)).catch(() => {})
  })
  // From the reminder of a timed habit: its Start page.
  $effect(() => {
    const r = router.route
    if (r.name === 'habits' && r.sit && r.id && habits.loaded) {
      const id = r.id
      untrack(() => sittings.offer(id))
      history.replaceState(null, '', `#/habits/${id}`)
      router.route = { name: 'habits', id }
    }
  })
  // Find out whether a calendar is connected, once logged in.
  $effect(() => {
    if (store.loggedIn && !calendar.checked) calendar.checkStatus()
  })
  $effect(() => {
    if (store.loggedIn) {
      tabs.refresh()
      evening.refresh()
    }
  })
  $effect(() => {
    if (store.loggedIn && !goals.loaded) goals.refresh()
  })
  $effect(() => {
    if (store.loggedIn && tabs.on('goals') && !habits.loaded) habits.refresh()
  })
  $effect(() => {
    if (store.loggedIn && tabs.on('workouts') && !workouts.loaded) workouts.refresh()
  })
  $effect(() => {
    if (store.loggedIn && tabs.on('cleaning') && !cleaning.loaded) cleaning.refresh()
  })
  $effect(() => {
    if (store.loggedIn && tabs.on('kitchen') && !kitchen.loaded) kitchen.refresh()
  })
  $effect(() => {
    if (store.loggedIn && !gather.loaded) gather.refresh()
  })
  $effect(() => {
    if (store.loggedIn && tabs.on('chat') && !chat.loaded) chat.refresh()
  })
  $effect(() => {
    if (store.loggedIn && tabs.on('chat') && !forum.loaded) forum.refresh()
  })

  const t = $derived(today())
  const counts = $derived({
    today: store.planned.filter((x) => !x.done && x.due_date && x.due_date <= t).length,
  })

  const active = $derived(
    router.route.name === 'project' || router.route.name === 'label'
      ? 'projects'
      : router.route.name === 'plant'
        ? 'plants'
        : router.route.name === 'goal' || router.route.name === 'habits'
          ? 'goals'
          : router.route.name === 'gathering'
            ? 'gather'
            : router.route.name === 'wishlist' || router.route.name === 'sharedwishlist'
              ? 'wishes'
              : router.route.name === 'boards'
                ? 'chat'
                : router.route.name === 'evening'
                  ? 'today'
                  : router.route.name,
  )
  let more = $state(false)
  // Unread chat messages, and new replies in topics you take part in.
  const chatUnread = $derived(chat.unread + forum.unread)
  const gear =
    'M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z'
</script>

<OopsBar />
{#if !store.loggedIn}
  <Login />
{:else}
  <div class="shell">
    <aside class="side" style:--tab-count={tabs.shown.length}>
      <div class="brand"><img src="./icon-192.png" alt="" width="30" height="30" />TUDU</div>
      <div class="scroll">
      <nav>
        {#each tabs.shown as item (item.key)}
          <a href={item.href} class="tab" class:phone-hidden={!tabs.bar.some((t) => t.key === item.key)} class:active={active === item.key} aria-current={active === item.key ? 'page' : undefined}>
            <span class="tile"><TabPicture tab={item.key} /></span>
            <span class="label">{item.label}</span>
            {#if item.key === 'today' && counts.today}<span class="badge">{counts.today}</span>{/if}
            {#if item.key === 'chat' && chatUnread}<span class="badge unread">{chatUnread}</span>{/if}
          </a>
        {/each}
        {#if tabs.more.length}
          <button type="button" class="tab more" class:active={tabs.more.some((t) => t.key === active)} aria-haspopup="dialog" onclick={() => (more = true)}>
            <span class="tile minis">
              {#each tabs.more.slice(0, 4) as t (t.key)}<TabPicture tab={t.key} />{/each}
            </span>
            <span class="label">{tr('More')}</span>
          </button>
        {/if}
      </nav>
      {#if tabs.on('projects') && store.listProjects.length}
        <div class="side-projects">
          <h3>{tr('Projects')}</h3>
          {#each store.listProjects as p (p.id)}
            <a
              href="#/projects/{p.id}"
              class:active={router.route.name === 'project' && router.route.id === p.id}
            >
              <span class="mark"><ProjectMark icon={p.icon} color={p.color} /></span>
              <span class="label"><EmojiText text={p.name} /></span>
              {#if p.task_count - p.done_count}<span class="badge">{p.task_count - p.done_count}</span>{/if}
            </a>
          {/each}
        </div>
      {/if}
      {#if store.labels.length}
        <div class="side-projects">
          <h3>{tr('Labels')}</h3>
          {#each store.labels as l (l.id)}
            <a href="#/labels/{l.id}" class:active={router.route.name === 'label' && router.route.id === l.id}>
              <span class="hash" style:color={l.color}>#</span>
              <span class="label">{l.name}</span>
            </a>
          {/each}
        </div>
      {/if}
      </div>
      <a href="#/settings" class="settings-link" class:active={active === 'settings'}>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d={gear} /></svg>
        <span class="label">{tr('Settings')}</span>
      </a>
    </aside>

    <main class="main" class:timing={!!store.timing}>
      {#if tabs.on('chat') && router.route.name !== 'chat' && router.route.name !== 'boards'}
        <a href={chat.unread || !forum.unread ? '#/chat' : '#/boards'} class="phone-chat" aria-label={chatUnread ? tr('Pigeon Post, {chatUnread} unread', { chatUnread }) : tr('Pigeon Post')}>
          <TabPicture tab="chat" />
          {#if chatUnread}<span class="dot">{chatUnread}</span>{/if}
        </a>
      {/if}
      <a href="#/settings" class="phone-settings" aria-label={tr('Settings')}>
        <svg viewBox="0 0 24 24" aria-hidden="true"><path d={gear} /></svg>
      </a>
      {#if store.error}
        <div class="error-bar" role="alert">
          {store.error}
          <button class="ghost small" onclick={() => store.refresh()}>{tr('Retry')}</button>
        </div>
      {/if}
      {#if !store.loaded && !store.error}
        <p class="sub">{tr('Loading…')}</p>
      {:else if router.route.name === 'evening'}
        <Evening />
      {:else if router.route.name === 'week'}
        <Week start={router.route.start} />
      {:else if router.route.name === 'calendar'}
        <Calendar view={router.route.view} date={router.route.date} />
      {:else if router.route.name === 'projects'}
        <Projects />
      {:else if router.route.name === 'plants'}
        <Plants />
      {:else if router.route.name === 'plant'}
        {#key router.route.id}<PlantView id={router.route.id} />{/key}
      {:else if router.route.name === 'cleaning'}
        <CleaningView />
      {:else if router.route.name === 'organizer' && router.route.id}
        {#key router.route.id}<PlaceView id={router.route.id} />{/key}
      {:else if router.route.name === 'organizer' && router.route.overhaul}
        <OverhaulView />
      {:else if router.route.name === 'organizer'}
        <OrganizerView />
      {:else if router.route.name === 'kitchen'}
        <KitchenView />
      {:else if router.route.name === 'prepare'}
        <Prepare />
      {:else if router.route.name === 'goals'}
        <Goals />
      {:else if router.route.name === 'goal'}
        {#key router.route.id}<GoalView id={router.route.id} />{/key}
      {:else if router.route.name === 'habits'}
        <Habits open={router.route.id} />
      {:else if router.route.name === 'workouts' && router.route.uid}
        {#key router.route.uid}<WorkoutView uid={router.route.uid} />{/key}
      {:else if router.route.name === 'workouts'}
        <Workouts />
      {:else if router.route.name === 'gather'}
        <Gather />
      {:else if router.route.name === 'gathering'}
        {#key router.route.id}<GatheringView id={router.route.id} />{/key}
      {:else if router.route.name === 'wishes'}
        <Wishes />
      {:else if router.route.name === 'sharedwishlist'}
        {#key router.route.id}<SharedWishListView id={router.route.id} />{/key}
      {:else if router.route.name === 'wishlist'}
        {#key router.route.id}<WishListView id={router.route.id} />{/key}
      {:else if router.route.name === 'chat'}
        <Chat id={router.route.id} />
      {:else if router.route.name === 'boards'}
        <Boards board={router.route.board} topic={router.route.topic} />
      {:else if router.route.name === 'journal'}
        <Journal day={router.route.date} />
      {:else if router.route.name === 'notes'}
        <Notes uid={router.route.uid} />
      {:else if router.route.name === 'settings'}
        <Settings section={router.route.section} />
      {:else if router.route.name === 'project'}
        {#key router.route.id}<Project id={router.route.id} />{/key}
      {:else if router.route.name === 'label'}
        {#key router.route.id}<LabelView id={router.route.id} />{/key}
      {:else}
        <Today day={router.route.name === 'today' ? router.route.date : undefined} />
      {/if}
      {#if store.loaded && !['chat', 'boards'].includes(router.route.name)}<Mascot page={router.route.name === 'evening' ? 'evening' : active} /><Border />{/if}
    </main>
  </div>
  <MoreTabs bind:open={more} {active} />
  <TaskEditor />
  <TaskMenu />
  <TimerBar />
  <SitScreen />
  <NotifyOffer />
  <Toast />
  <EmojiSuggest />
  <DragLayer />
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
    padding: 22px 14px 16px;
    background: var(--side);
    color: var(--side-text);
    display: flex;
    flex-direction: column;
    gap: 18px;
  }
  .brand {
    display: flex;
    align-items: center;
    gap: 10px;
    font-family: var(--font-head);
    font-weight: 700;
    font-size: 26px;
    letter-spacing: 0.02em;
    padding: 0 10px;
  }
  .brand img {
    flex: none;
    width: 30px;
    height: 30px;
  }
  /* The tabs, projects and labels scroll together when they don't fit; Settings stays in view. */
  .scroll {
    flex: 1;
    min-height: 0;
    overflow-y: auto;
    scrollbar-width: thin;
    scrollbar-color: color-mix(in srgb, var(--side-muted) 45%, transparent) transparent;
    display: flex;
    flex-direction: column;
    gap: 18px;
    /* Room for the open tab's ring. */
    margin: 0 -6px;
    padding: 2px 6px;
  }
  nav,
  .side-projects {
    flex: none;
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
  /* Tab pictures: the same size and spacing everywhere. */
  .tile {
    flex: none;
    border-radius: 8px;
    transition:
      transform 0.18s ease,
      box-shadow 0.18s ease;
  }
  .side a.tab {
    padding: 5px 10px;
  }
  .tab:not(.active) .tile {
    opacity: 0.88;
  }
  .tab:hover .tile {
    opacity: 1;
    transform: translateY(-1px);
  }
  /* The open tab: lifted a little, in a highlighter ring, the picture itself unchanged. */
  .tab.active .tile {
    transform: scale(1.06);
    box-shadow:
      0 0 0 2px var(--side),
      0 0 0 4px var(--tab-ring, var(--hl));
  }
  @media (prefers-reduced-motion: reduce) {
    .tile {
      transition: none;
    }
  }
  .more {
    display: none;
  }
  /* Laptops and other low windows: smaller pictures, so every tab fits without scrolling. */
  @media (min-width: 721px) and (max-height: 860px) {
    .side {
      --pic-w: 26px;
      gap: 12px;
      padding: 14px 14px 10px;
    }
    .side a.tab {
      padding: 4px 10px;
      font-size: 14px;
    }
    .side .scroll {
      gap: 12px;
    }
  }
  /* Larger tab pictures: as large as the window's height has room for with every tab in view. */
  @media (min-width: 721px) {
    :global(:root[data-tabs='big']) .side {
      --pic-w: clamp(30px, calc(((100dvh - 172px) / var(--tab-count) - 6px) * 11 / 12), 46px);
    }
    :global(:root[data-tabs='big']) .side a.tab {
      padding-top: 2px;
      padding-bottom: 2px;
    }
  }
  .mark {
    width: 20px;
    display: inline-flex;
    justify-content: center;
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
    flex: none;
  }
  .phone-settings,
  .phone-chat {
    display: none;
  }
  .badge.unread {
    background: var(--pen);
    color: var(--on-pen);
    border-radius: 9px;
    padding: 0 6px;
    font-weight: 600;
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
      padding: 6px max(4px, env(safe-area-inset-right)) calc(4px + env(safe-area-inset-bottom)) max(4px, env(safe-area-inset-left));
      flex-direction: row;
      z-index: 10;
      --pic-w: var(--tab-w-bar, 36px);
    }
    .scroll {
      display: contents;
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
    .side .tab {
      display: flex;
      align-items: center;
      flex-direction: column;
      gap: 3px;
      font-size: 11px;
      line-height: 1.2;
      padding: 4px 1px 2px;
      min-width: 0;
      flex: 1 1 0;
      max-width: 96px;
      position: relative;
      border-radius: 10px;
    }
    .side .tab.active {
      background: none;
      color: var(--side-text);
    }
    .more {
      border: 0;
      background: none;
      color: var(--side-text);
      font-weight: 400;
    }
    .more.active {
      font-weight: 600;
    }
    /* More: the first few tabs behind it, in miniature. */
    .minis {
      --pic-w: calc(var(--tab-w-bar, 36px) * 5 / 12);
      width: var(--tab-w-bar, 36px);
      height: calc(var(--tab-w-bar, 36px) * 13 / 12);
      display: grid;
      grid-template-columns: 1fr 1fr;
      place-items: center;
      align-content: space-evenly;
      padding: 1px;
      background: rgb(255 255 255 / 0.1);
      box-shadow: inset 0 0 0 1px rgb(255 255 255 / 0.16);
    }
    .tab.active .tile {
      transform: translateY(-2px) scale(1.06);
    }
    .side .tab .label {
      flex: none;
      max-width: 100%;
    }
    :global(:lang(ja)) .side .tab .label {
      font-size: 9px;
      letter-spacing: -0.4px;
    }
    .side a .badge {
      position: absolute;
      top: 1px;
      left: calc(50% + 8px);
      font-size: 10px;
      background: var(--pen);
      color: var(--on-pen);
      border-radius: 8px;
      padding: 0 5px;
    }
    .side a.active .badge {
      color: #fff;
    }
    .main {
      padding: 20px 18px calc(96px + var(--tab-grow, 0px));
      position: relative;
    }
    .main.timing {
      padding-bottom: calc(170px + var(--tab-grow, 0px));
    }
    .side .tab.phone-hidden {
      display: none;
    }
    .phone-chat {
      display: grid;
      place-items: center;
      position: absolute;
      top: 18px;
      right: 50px;
      width: 40px;
      height: 40px;
      --pic-w: var(--tab-w-chat, 30px);
    }
    .phone-chat .dot {
      position: absolute;
      top: 2px;
      right: 0;
      min-width: 16px;
      height: 16px;
      padding: 0 4px;
      box-sizing: border-box;
      border-radius: 8px;
      background: var(--pen);
      color: var(--on-pen);
      font-size: 10px;
      font-weight: 700;
      display: grid;
      place-items: center;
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
  :global(:root[data-theme='analogue']) .side {
    --tab-ring: #c99d4e;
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
  @media (max-width: 720px) {
    :global(:root[data-theme='analogue']) .side {
      box-shadow:
        inset 0 3px 0 #2e1a0d,
        inset 0 4px 0 rgb(230 200 130 / 0.45),
        0 -4px 14px rgb(60 35 10 / 0.35);
    }
    :global(:root[data-theme='analogue']) .side a.active,
    :global(:root[data-theme='analogue']) .side .more.active {
      color: #f0d68f;
      box-shadow: inset 0 -2px 0 #c99d4e;
    }
  }
</style>
