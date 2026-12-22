<script lang="ts">
  import { api } from '../api'
  import { gather } from '../gather.svelte'
  import { go } from '../router.svelte'
  import type { ChatPerson, Gathering } from '../types'

  /** Who else with an account here plans along. */
  let { g }: { g: Gathering } = $props()

  let people = $state<ChatPerson[]>([])
  let leaving = $state(false)
  $effect(() => {
    if (g.mine) api.chatPeople().then((list) => (people = list), () => {})
  })

  const others = $derived(people.filter((p) => !g.members.some((m) => m.me && m.user_id === p.id)))
  const planning = $derived(g.members.filter((m) => !m.owner).map((m) => m.user_id))

  const toggle = (id: number) =>
    gather.act(g.id, 'PUT', 'members', { user_ids: planning.includes(id) ? planning.filter((x) => x !== id) : [...planning, id] }, true)

  async function leave() {
    if (!(await gather.send(g.id, 'POST', 'leave'))) return
    await gather.refresh()
    go('/gather')
  }
</script>

<div class="gather-part">
  {#if g.mine}
    <p class="hint">People on your Tudu who can see and change this plan. You can give them tasks.</p>
    <div class="chips">
      {#each others as p (p.id)}<button aria-pressed={planning.includes(p.id)} onclick={() => toggle(p.id)}>{p.username}</button>{:else}<span class="hint">There's nobody else on your Tudu yet. An admin can add people in Settings.</span>{/each}
    </div>
  {:else}
    <p class="hint">
      {g.members.find((m) => m.owner)?.username} made this plan, and you plan along.
      {#if leaving}
        <button class="danger small" onclick={leave}>Leave, and give your tasks back</button>
        <button class="ghost small" onclick={() => (leaving = false)}>Stay</button>
      {:else}
        <button class="ghost small" onclick={() => (leaving = true)}>Leave…</button>
      {/if}
    </p>
  {/if}
</div>
