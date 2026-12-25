import { ref } from 'vue'

// Which screen is showing. One ref for the whole app, so any screen can hand over to another.
const view = ref('menu')

export function useNav() {
  return {
    view,
    go(next) {
      view.value = next
    }
  }
}
