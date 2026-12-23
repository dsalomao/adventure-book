import { Component, computed, input } from '@angular/core';

/** Outlines on a 24 by 24 grid. */
const PATHS = {
  back: 'M20 12H4M10 6l-6 6 6 6',
  book: 'M12 6v14M12 6c-2-1.5-5-2-9-2v14c4 0 7 .5 9 2 2-1.5 5-2 9-2V4c-4 0-7 .5-9 2z',
  clock: 'M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18zM12 7v5l3 2',
  filter: 'M3 5h18l-7 8v6l-4 2v-8z',
  heart: 'M12 20.5C5 15.5 3 12 3 8.7A4.7 4.7 0 0 1 12 6.8 4.7 4.7 0 0 1 21 8.7c0 3.3-2 6.8-9 11.8z',
  save: 'M4 4h12l4 4v12H4zM8 4v5h7V4M7 20v-7h10v7',
  search: 'M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13zM15.5 15.5L20 20',
  sparkle: 'M12 3l2.2 6.8L21 12l-6.8 2.2L12 21l-2.2-6.8L3 12l6.8-2.2z',
  star: 'M12 3l2.7 5.9 6.3.7-4.7 4.3 1.3 6.3L12 17l-5.6 3.2 1.3-6.3L3 9.6l6.3-.7z',
  warning: 'M12 4L2.5 20h19zM12 10v4.5M12 17.2v.1',
};

/** A decorative icon in the colour of the text around it. Screen readers skip it. */
@Component({
  selector: 'app-icon',
  template: `<svg viewBox="0 0 24 24" aria-hidden="true"><path [attr.d]="path()" /></svg>`,
  styles: `
    :host {
      display: inline-flex;
    }

    svg {
      width: 1.2em;
      height: 1.2em;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.8;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
  `,
})
export class Icon {
  readonly name = input.required<keyof typeof PATHS>();
  protected readonly path = computed(() => PATHS[this.name()]);
}
