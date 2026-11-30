import { Component, OnInit, computed, inject, signal } from '@angular/core';

import { Indicadores, ReportesService } from '../reportes.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent, TarjetaDatoComponent } from '../ui/ui';

@Component({
  selector: 'app-reportes',
  imports: [EncabezadoPaginaComponent, TarjetaDatoComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './reportes.component.html',
  styleUrl: './reportes.component.css',
})
export class ReportesComponent implements OnInit {
  private readonly servicio = inject(ReportesService);

  readonly desde = signal('');
  readonly hasta = signal('');
  readonly cargando = signal(false);
  readonly indicadores = signal<Indicadores | null>(null);
  readonly error = signal<string | null>(null);

  readonly totalCanales = computed(() =>
    (this.indicadores()?.porCanal ?? []).reduce(
      (totales, canal) => ({
        reservas: totales.reservas + canal.reservas,
        ingresos: totales.ingresos + canal.ingresos,
        habitacionesNocheReales: totales.habitacionesNocheReales + canal.habitacionesNocheReales,
        habitacionesNocheProyectadas: totales.habitacionesNocheProyectadas + canal.habitacionesNocheProyectadas,
        ingresoAlojamientoReal: totales.ingresoAlojamientoReal + canal.ingresoAlojamientoReal,
        ingresoAlojamientoProyectado:
          totales.ingresoAlojamientoProyectado + canal.ingresoAlojamientoProyectado,
      }),
      {
        reservas: 0,
        ingresos: 0,
        habitacionesNocheReales: 0,
        habitacionesNocheProyectadas: 0,
        ingresoAlojamientoReal: 0,
        ingresoAlojamientoProyectado: 0,
      },
    ),
  );

  ngOnInit(): void {
    this.consultar();
  }

  cambiarDesde(evento: Event): void {
    this.desde.set((evento.target as HTMLInputElement).value);
  }

  cambiarHasta(evento: Event): void {
    this.hasta.set((evento.target as HTMLInputElement).value);
  }

  consultar(): void {
    const desde = this.desde() || undefined;
    const hasta = this.hasta() || undefined;
    if (desde && hasta && desde >= hasta) {
      this.error.set('El rango de fechas es inválido: «desde» debe ser anterior a «hasta».');
      return;
    }

    this.cargando.set(true);
    this.error.set(null);
    this.servicio.indicadores(desde, hasta).subscribe({
      next: (respuesta) => {
        this.indicadores.set(respuesta);
        this.cargando.set(false);
      },
      error: () => {
        this.indicadores.set(null);
        this.error.set('No se pudieron cargar los indicadores del periodo.');
        this.cargando.set(false);
      },
    });
  }

  importe(valor: number): string {
    const moneda = this.indicadores()?.moneda ?? '';
    return `${valor.toFixed(2)}${moneda ? ' ' + moneda : ''}`;
  }

  porcentaje(valor: number): string {
    return `${valor.toFixed(2)} %`;
  }

  anchoOcupacion(valor: number, disponibles: number): string {
    if (disponibles <= 0 || valor <= 0) return '0%';
    return `${Math.min(100, Math.max(2, valor * 100 / disponibles))}%`;
  }

  criterioFueraDeServicio(criterio: string): string {
    return criterio === 'ESTADO_ACTUAL'
      ? 'Las habitaciones fuera de servicio se excluyen según su estado actual; no se reconstruye su estado histórico.'
      : `Criterio de habitaciones fuera de servicio: ${criterio}.`;
  }
}
