import { Component, OnInit, inject, signal } from '@angular/core';

import { BitacoraEntry, BitacoraService } from '../bitacora.service';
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
  readonly desde = signal('');
  readonly hasta = signal('');
  readonly limite = signal(50);
  readonly entradas = signal<BitacoraEntry[]>([]);
  readonly cargando = signal(false);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.consultar();
  }

  cambiarEntidad(evento: Event): void {
    this.entidad.set((evento.target as HTMLInputElement).value);
  }

  cambiarDesde(evento: Event): void {
    this.desde.set((evento.target as HTMLInputElement).value);
  }

  cambiarHasta(evento: Event): void {
    this.hasta.set((evento.target as HTMLInputElement).value);
  }

  cambiarLimite(evento: Event): void {
    const valor = Number((evento.target as HTMLInputElement).value);
    this.limite.set(Number.isFinite(valor) && valor > 0 ? Math.trunc(valor) : 50);
  }

  consultar(): void {
    this.cargando.set(true);
    this.error.set(null);
    this.servicio
      .listar({
        entidad: this.entidad().trim() || undefined,
        desde: this.desde() || undefined,
        hasta: this.hasta() || undefined,
        limite: this.limite(),
      })
      .subscribe({
        next: (respuesta) => {
          this.entradas.set(respuesta);
          this.cargando.set(false);
        },
        error: () => {
          this.entradas.set([]);
          this.error.set('No se pudo cargar la bitácora.');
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
    return texto ?? '—';
  }
}
