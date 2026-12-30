<script lang="ts">
  import { tr } from '../lib/i18n'
  import Giving from '../lib/Giving.svelte'
  import type { GivingList, Taken } from '../lib/types'
  import { call, setKey, token } from './client'

  /**
   * A wish list, for the people who might give something from it. What is reserved is fetched and
   * shown only after the visitor has said that the list isn't their own, so that someone who opens
   * their own link doesn't spoil the surprise.
   */
  let { data, refresh }: { data: GivingList; refresh: () => Promise<void> } = $props()

  type Answer = Taken & { key: string | null }

  const GIVING = `tudu-giving.${token}`
  let giving = $state(false)
  let own = $state(false)
  try {
    giving = localStorage.getItem(GIVING) === '1'
  } catch {
    /* storage unavailable */
  }

  function give() {
    giving = true
    try {
      localStorage.setItem(GIVING, '1')
    } catch {
      /* asked again next time */
    }
  }

  function keep(answer: Answer): Taken {
    if (answer.key) setKey(answer.key)
    return answer
  }
</script>

<Giving
  {data}
  {giving}
  {refresh}
  picture={(w) => new URL(`../api/open/${token}/pictures/${w.image}`, location.href).href}
  load={async () => keep(await call<Answer>('GET', '/taken'))}
  reserve={async (wish_id, count, word) => keep(await call<Answer>('POST', '/reserve', { wish_id, count, word }))}
  undo={async (wish_id, word) => keep(await call<Answer>('POST', '/undo', { wish_id, word }))}
>
  {#snippet gate()}
    <div class="gate">
      {#if own}
        <p>{tr("Then here it is as your guests see it, but without what's reserved. That stays a surprise.")}</p>
        <button class="ghost small" onclick={() => (own = false)}>{tr("It isn't mine")}</button>
      {:else}
        <p><strong>{tr('Is this your own list?')}</strong> {tr("Then you shouldn't see what others have reserved.")}</p>
        <div class="buttons">
          <button class="primary" onclick={give}>{tr("No, I'm finding a gift")}</button>
          <button class="ghost" onclick={() => (own = true)}>{tr("Yes, it's mine")}</button>
        </div>
      {/if}
    </div>
  {/snippet}
</Giving>

<style>
  .gate {
    border: 1.5px dashed var(--border-strong);
    border-radius: 12px;
    padding: 14px 16px;
    margin-bottom: 18px;
    background: var(--surface);
    text-align: center;
  }
  .gate p {
    margin: 0 0 12px;
  }
  .buttons {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: center;
    gap: 8px 12px;
    margin-top: 10px;
  }
</style>
