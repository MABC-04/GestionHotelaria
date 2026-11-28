import { Component, input } from '@angular/core';

/** Piezas visuales compartidas por todas las pantallas de la Fase B. */

@Component({
  selector: 'app-encabezado-pagina',
  template: `
    <header class="cabecera-pagina">
      @if (etiqueta()) {
        <p class="etiqueta">{{ etiqueta() }}</p>
      }
      <h1>{{ titulo() }}</h1>
      @if (subtitulo()) {
        <p class="subtitulo">{{ subtitulo() }}</p>
      }
      <div class="acciones"><ng-content /></div>
    </header>
  `,
  styles: `
    .cabecera-pagina { margin-bottom: 22px; }
    h1 {
      margin: 8px 0 6px;
      font-family: var(--serif);
      font-size: clamp(2rem, 5vw, 2.8rem);
      letter-spacing: -0.02em;
    }
    .subtitulo { margin: 0; color: var(--tenue); }
    .acciones { margin-top: 14px; }
  `,
})
export class EncabezadoPaginaComponent {
  readonly etiqueta = input<string>('');
  readonly titulo = input.required<string>();
  readonly subtitulo = input<string>('');
}

@Component({
  selector: 'app-tarjeta-dato',
  template: `
    <article class="dato">
      <span class="dato__clave">{{ etiqueta() }}</span>
      <strong class="dato__valor">{{ valor() }}</strong>
      @if (pie()) {
        <span class="dato__pie">{{ pie() }}</span>
      }
    </article>
  `,
})
export class TarjetaDatoComponent {
  readonly etiqueta = input.required<string>();
  readonly valor = input.required<string | number>();
  readonly pie = input<string>('');
}

@Component({
  selector: 'app-aviso',
  template: `
    <p class="aviso" [class.aviso--error]="tipo() === 'error'"><ng-content /></p>
  `,
})
export class AvisoComponent {
  readonly tipo = input<'info' | 'error'>('info');
}

@Component({
  selector: 'app-estado-vacio',
  template: `<p class="vacio">{{ mensaje() }}</p>`,
  styles: `
    .vacio { margin: 14px 0; padding: 18px; border: 1px dashed var(--borde);
             border-radius: 10px; color: var(--tenue); font-size: 0.88rem; }
  `,
})
export class EstadoVacioComponent {
  readonly mensaje = input.required<string>();
}
