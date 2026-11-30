import { Component, OnInit, computed, inject, signal } from '@angular/core';

import { BitacoraEntry, BitacoraService, PaginaBitacora } from '../bitacora.service';
import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

@Component({
  selector: 'app-bitacora',
  imports: [EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './bitacora.component.html',
  styleUrl: './bitacora.component.css',
})
export class BitacoraComponent implements OnInit {
  private readonly servicio = inject(BitacoraService);

  readonly entidad = signal('');
  readonly actor = signal('');
  readonly accion = signal('');
  readonly desde = signal('');
  readonly hasta = signal('');
  readonly tamano = signal(25);
  readonly entradas = signal<BitacoraEntry[]>([]);
  readonly pagina = signal<PaginaBitacora | null>(null);
  readonly cargando = signal(false);
  readonly error = signal<string | null>(null);
  readonly resumenPagina = computed(() => {
    const pagina = this.pagina();
    if (!pagina || pagina.totalElementos === 0) return 'Sin resultados';
    const primero = pagina.pagina * pagina.tamano + 1;
    const ultimo = Math.min(primero + pagina.contenido.length - 1, pagina.totalElementos);
    return `${primero}–${ultimo} de ${pagina.totalElementos}`;
  });

  ngOnInit(): void {
    this.consultar();
  }

  cambiarEntidad(evento: Event): void {
    this.entidad.set((evento.target as HTMLInputElement).value);
  }

  cambiarActor(evento: Event): void {
    this.actor.set((evento.target as HTMLInputElement).value);
  }

  cambiarAccion(evento: Event): void {
    this.accion.set((evento.target as HTMLInputElement).value);
  }

  cambiarDesde(evento: Event): void {
    this.desde.set((evento.target as HTMLInputElement).value);
  }

  cambiarHasta(evento: Event): void {
    this.hasta.set((evento.target as HTMLInputElement).value);
  }

  cambiarTamano(evento: Event): void {
    const valor = Number((evento.target as HTMLInputElement).value);
    this.tamano.set([10, 25, 50, 100].includes(valor) ? valor : 25);
    this.consultar(0);
  }

  consultar(numeroPagina = 0): void {
    if (this.desde() && this.hasta() && this.desde() >= this.hasta()) {
      this.error.set('El rango debe tener una fecha «desde» anterior a «hasta».');
      return;
    }
    this.cargando.set(true);
    this.error.set(null);
    this.servicio
      .listar({
        entidad: this.entidad().trim() || undefined,
        actor: this.actor().trim() || undefined,
        accion: this.accion().trim() || undefined,
        desde: this.desde() || undefined,
        hasta: this.hasta() || undefined,
        pagina: Math.max(0, numeroPagina),
        tamano: this.tamano(),
      })
      .subscribe({
        next: (respuesta) => {
          this.pagina.set(respuesta);
          this.entradas.set(respuesta.contenido);
          this.cargando.set(false);
        },
        error: (error) => {
          this.entradas.set([]);
          this.pagina.set(null);
          this.error.set(mensajeErrorApi(error, 'No se pudo cargar la bitácora.'));
          this.cargando.set(false);
        },
      });
  }

  /** Fechas ISO legibles y deterministas, sin depender de la configuración regional. */
  formatearFecha(iso: string): string {
    const partes = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})/.exec(iso);
    return partes ? `${partes[3]}/${partes[2]}/${partes[1]} ${partes[4]}:${partes[5]}` : iso;
  }

  valor(texto: string | null): string {
    // El marcador del backend es el valor final visible: nunca se intenta resolverlo.
    if (texto === '[REDACTADO]') return '[REDACTADO]';
    return texto ?? '—';
  }
}
