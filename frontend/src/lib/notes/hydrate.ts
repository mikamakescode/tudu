/**
 * Attached pictures, sound and video in a note need the login to load, so the
 * Markdown leaves data-file="id" on them and this fills in the real address.
 */
export function hydrate(root: HTMLElement, url: (id: number) => Promise<string>) {
  for (const el of root.querySelectorAll<HTMLImageElement | HTMLMediaElement>('[data-file]')) {
    const id = Number(el.dataset.file)
    if (!id || el.dataset.loaded === String(id)) continue
    el.dataset.loaded = String(id)
    url(id).then(
      (u) => {
        el.src = u
      },
      () => {
        el.classList.add('broken')
      },
    )
  }
}

/** Download an attachment (file links in a note). */
export async function download(id: number, name: string, url: (id: number) => Promise<string>) {
  const a = document.createElement('a')
  a.href = await url(id)
  a.download = name
  document.body.append(a)
  a.click()
  a.remove()
}
