import { DecimalPipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { Router } from '@angular/router';

import { Disponibilidad, DisponibilidadService, HabitacionDisponible } from '../disponibilidad.service';
import { InventarioService } from '../inventario.service';
import { AvisoComponent, EncabezadoPaginaComponent } from '../ui/ui';

type TipoOpcion = { codigo: string; nombre: string };

@Component({
  selector: 'app-disponibilidad',
  imports: [DecimalPipe, EncabezadoPaginaComponent, AvisoComponent],
  templateUrl: './disponibilidad.component.html',
  styleUrl: './disponibilidad.component.css',
})
export class DisponibilidadComponent implements OnInit {
  private readonly servicio = inject(DisponibilidadService);
  private readonly inventario = inject(InventarioService);
  private readonly router = inject(Router);

  readonly desde = signal('2026-11-20');
  readonly hasta = signal('2026-11-23');
  readonly tipo = signal('');
  readonly tipos = signal<TipoOpcion[]>([]);
  readonly resultado = signal<Disponibilidad | null>(null);
  readonly cargando = signal(false);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.inventario.habitaciones().subscribe({
      next: (habitaciones) => {
        const vistos = new Map<string, string>();
        for (const habitacion of habitaciones) {
          vistos.set(habitacion.tipoCodigo, habitacion.tipoNombre);
        }
        this.tipos.set(
          [...vistos].map(([codigo, nombre]) => ({ codigo, nombre })),
        );
      },
      error: () => this.error.set('No se pudo cargar el inventario de habitaciones.'),
    });
  }

  reservar(habitacion: HabitacionDisponible): void {
    const respuesta = this.resultado();
    if (!respuesta) return;
    this.router.navigate(['/reservas/nueva'], {
      queryParams: {
        habitacion: habitacion.habitacionId,
        numero: habitacion.numero,
        desde: respuesta.desde,
        hasta: respuesta.hasta,
      },
    });
  }

  fecha(iso: string): string {
    return iso;
  }

  importe(valor: number | null, moneda: string): string {
    return valor === null ? '—' : `${valor.toFixed(2)} ${moneda}`;
  }

  nochesSinPrecio(fechas: string[]): string {
    return fechas.map((fecha) => this.fecha(fecha)).join(', ');
  }

  cambiarDesde(evento: Event): void {
    this.desde.set((evento.target as HTMLInputElement).value);
  }

  cambiarHasta(evento: Event): void {
    this.hasta.set((evento.target as HTMLInputElement).value);
  }

  cambiarTipo(evento: Event): void {
    this.tipo.set((evento.target as HTMLSelectElement).value);
  }

  buscar(): void {
    this.cargando.set(true);
    this.error.set(null);
    this.servicio
      .consultar(this.desde(), this.hasta(), this.tipo() || undefined)
      .subscribe({
        next: (respuesta) => {
          this.resultado.set(respuesta);
          this.cargando.set(false);
        },
        error: (fallo: { error?: { mensaje?: string } }) => {
          this.resultado.set(null);
          this.error.set(
            fallo?.error?.mensaje ?? 'No se pudo consultar la disponibilidad.',
          );
          this.cargando.set(false);
        },
      });
  }
}
