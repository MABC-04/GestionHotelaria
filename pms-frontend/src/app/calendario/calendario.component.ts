import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import {
  Calendario,
  CalendarioService,
  DiasCalendario,
  EstadoCalendario,
  OcupacionCalendario,
  RetencionCalendario,
} from '../calendario.service';
import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

interface Tramo {
  columna: string;
  noches: number;
}

const MILIS_DIA = 86_400_000;

function fechaUtc(fecha: string): number {
  const [anio, mes, dia] = fecha.split('-').map(Number);
  return Date.UTC(anio, mes - 1, dia);
}

function desplazar(fecha: string, dias: number): string {
  return new Date(fechaUtc(fecha) + dias * MILIS_DIA).toISOString().slice(0, 10);
}

function diferencia(desde: string, hasta: string): number {
  return Math.round((fechaUtc(hasta) - fechaUtc(desde)) / MILIS_DIA);
}

@Component({
  selector: 'app-calendario',
  imports: [RouterLink, EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './calendario.component.html',
  styleUrl: './calendario.component.css',
})
export class CalendarioComponent implements OnInit {
  private readonly servicio = inject(CalendarioService);

  readonly calendario = signal<Calendario | null>(null);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly desde = signal('');
  readonly dias = signal<DiasCalendario>(7);
  readonly tipo = signal('');
  readonly piso = signal<number | null>(null);
  readonly habitacion = signal('');
  readonly estado = signal<EstadoCalendario | ''>('');
  readonly tiposConocidos = signal<string[]>([]);
  readonly pisosConocidos = signal<number[]>([]);
  readonly fechas = computed(() =>
    Array.from({ length: this.dias() }, (_, indice) => desplazar(this.desde(), indice)),
  );
  readonly columnas = computed(() => `150px repeat(${this.dias()}, minmax(48px, 1fr))`);
  readonly anchoMinimo = computed(() => `${150 + this.dias() * 48}px`);

  ngOnInit(): void {
    this.consultar();
  }

  consultar(): void {
    if (this.cargando() && this.calendario()) return;
    this.cargando.set(true);
    this.error.set(null);
    this.servicio.consultar({
      desde: this.desde() || undefined,
      dias: this.dias(),
      tipo: this.tipo() || undefined,
      piso: this.piso() ?? undefined,
      habitacion: this.habitacion().trim() || undefined,
      estado: this.estado() || undefined,
    }).subscribe({
      next: (calendario) => {
        this.calendario.set(calendario);
        this.desde.set(calendario.desde);
        this.tiposConocidos.update((actuales) =>
          [...new Set([...actuales, ...calendario.habitaciones.map((item) => item.tipo)])].sort(),
        );
        this.pisosConocidos.update((actuales) =>
          [...new Set([...actuales, ...calendario.habitaciones.map((item) => item.piso)])]
            .sort((primero, segundo) => primero - segundo),
        );
        this.cargando.set(false);
      },
      error: (error: unknown) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo consultar el calendario.'));
        this.cargando.set(false);
      },
    });
  }

  cambiarDias(valor: string): void {
    this.dias.set(Number(valor) as DiasCalendario);
    this.consultar();
  }

  cambiarPiso(valor: string): void {
    this.piso.set(valor === '' ? null : Number(valor));
  }

  mover(sentido: -1 | 1): void {
    this.desde.set(desplazar(this.desde(), sentido * this.dias()));
    this.consultar();
  }

  irHoy(): void {
    this.desde.set(this.calendario()?.fechaOperativa ?? '');
    this.consultar();
  }

  limpiarFiltros(): void {
    this.tipo.set('');
    this.piso.set(null);
    this.habitacion.set('');
    this.estado.set('');
    this.consultar();
  }

  tramo(entrada: string, salida: string): Tramo | null {
    const inicio = Math.max(0, diferencia(this.desde(), entrada));
    const fin = Math.min(this.dias(), diferencia(this.desde(), salida));
    if (fin <= inicio) return null;
    return { columna: `${inicio + 2} / span ${fin - inicio}`, noches: fin - inicio };
  }

  claseEstado(ocupacion: OcupacionCalendario): string {
    return `barra ocupacion ocupacion--${ocupacion.estado.toLowerCase()}`;
  }

  etiquetaOcupacion(ocupacion: OcupacionCalendario, noches: number): string {
    return `Reserva ${ocupacion.codigoConfirmacion}, ${ocupacion.estado}, ${ocupacion.entrada} a ${ocupacion.salida}, ${noches} noches`;
  }

  etiquetaRetencion(retencion: RetencionCalendario, noches: number): string {
    return `Retención activa, ${retencion.entrada} a ${retencion.salida}, ${noches} noches; expira ${retencion.expiraEn}`;
  }
}
