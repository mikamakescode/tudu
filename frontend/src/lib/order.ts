/** What's ticked goes to the bottom of its list; otherwise the order stays as it was. */
export function doneLast<T>(list: T[], done: (item: T) => boolean): T[] {
  return [...list.filter((x) => !done(x)), ...list.filter(done)]
}
