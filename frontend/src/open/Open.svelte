<script lang="ts">
  import { tr } from '../lib/i18n'
  import { onMount, type Component } from 'svelte'
  import { call } from './client'
  import LanguagePick from '../lib/LanguagePick.svelte'
  import OopsBar from '../lib/OopsBar.svelte'
  import Appointment from './Appointment.svelte'
  import Invitation from './Invitation.svelte'
  import WishList from './WishList.svelte'

  /** The kinds of page, by the name they have in the server (@open_page). */
  const pages: Record<string, Component<{ data: any; refresh: () => Promise<void> }>> = {
    invitation: Invitation,
    event: Appointment,
    wishlist: WishList,
  }

  interface Answer {
    kind: string
    title: string
    data: unknown
    /** The guest site's own copy: the person's TUDU isn't answering right now. */
    away?: boolean
  }

  let page = $state<Answer | null>(null)
  let error = $state('')

  async function refresh() {
    try {
      page = await call<Answer>('GET')
      document.title = page.title
      error = ''
    } catch (e) {
      // A page that is already open stays, unless its link was switched off.
      if (!page || (e as { status?: number }).status === 404) {
        page = null
        error = (e as Error).message
      }
    }
  }

  onMount(() => {
    refresh()
    const onVisible = () => document.visibilityState === 'visible' && refresh()
    document.addEventListener('visibilitychange', onVisible)
    return () => document.removeEventListener('visibilitychange', onVisible)
  })

  const Page = $derived(page ? pages[page.kind] : null)
</script>

<OopsBar />
<main>
  {#if page && Page}
    {#if page.away}
      <p class="away" role="status">{tr("You can read this page, but answers can't be saved right now. Try again a little later.")}</p>
    {/if}
    <Page data={page.data} {refresh} />
  {:else if error || page}
    <div class="gone">
      <p class="hand">{tr('Hmm.')}</p>
      <p>{error || tr("This page can't be shown.")}</p>
      <button class="ghost" onclick={refresh}>{tr('Try again')}</button>
    </div>
  {:else}
    <p class="sub">{tr('Loading…')}</p>
  {/if}
  <footer>
    <LanguagePick />
    {tr('Made with')} <a href="https://github.com/mikamakescode/tudu" target="_blank" rel="noreferrer">TUDU</a>
  </footer>
</main>

<style>
  main {
    max-width: 680px;
    margin: 0 auto;
    padding: 28px 18px 40px;
  }
  .away {
    background: var(--danger-soft);
    color: var(--danger);
    border-radius: var(--radius);
    padding: 10px 14px;
    margin: 0 0 18px;
  }
  .gone {
    text-align: center;
    padding: 18vh 0 10vh;
  }
  footer {
    margin-top: 48px;
    text-align: center;
    font-size: 13px;
    color: var(--muted);
  }
  footer a {
    color: inherit;
  }
</style>
