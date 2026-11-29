import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { EMPTY, catchError, exhaustMap, tap, timer } from 'rxjs';

import { AuthService } from '../auth.service';
import { mensajeErrorApi } from '../error-api';
import { EstadoLimpieza, LimpiezaService, TareaLimpieza } from '../limpieza.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

const SIGUIENTE: Partial<Record<EstadoLimpieza, EstadoLimpieza>> = {
  SUCIA: 'EN_LIMPIEZA',
  EN_LIMPIEZA: 'LIMPIA',
  LIMPIA: 'INSPECCIONADA',
};

const ETIQUETAS: Record<EstadoLimpieza, string> = {
  SUCIA: 'Iniciar limpieza',
  EN_LIMPIEZA: 'Marcar limpia',
  LIMPIA: 'Marcar inspeccionada',
  INSPECCIONADA: 'Inspeccionada',
};

@Component({
  selector: 'app-limpieza',
  imports: [EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  template: `
    <app-encabezado-pagina etiqueta="Operación" titulo="Limpieza"
      subtitulo="Cola priorizada de habitaciones · actualización automática" />
    @if (error(); as mensaje) {
      <app-aviso tipo="error" aria-live="polite">{{ mensaje }}</app-aviso>
    }
    @if (cargando()) {
      <app-estado-vacio mensaje="Consultando la cola de limpieza…" />
    } @else if (tareas().length === 0) {
      <app-estado-vacio mensaje="No hay habitaciones en la cola." />
    } @else {
      <div class="cola">
        @for (tarea of tareas(); track tarea.habitacionId; let posicion = $index) {
          <article class="panel tarea">
            <div>
              <p class="etiqueta">Prioridad {{ posicion + 1 }} · Piso {{ tarea.piso }}</p>
              <h2>Habitación {{ tarea.numero }}</h2>
              <span class="pildora">{{ tarea.estado }}</span>
              <p class="llegada">Próxima llegada confirmada: {{ tarea.proximaLlegadaConfirmada ?? 'Sin llegada próxima' }}</p>
            </div>
            @if (siguiente(tarea.estado); as estado) {
              @if (auth.tienePermiso('HABITACION_ESTADO_CAMBIAR')) {
                <button class="boton" type="button" [disabled]="actualizando() === tarea.habitacionId"
                  (click)="avanzar(tarea, estado)">
                  {{ actualizando() === tarea.habitacionId ? 'Actualizando…' : etiqueta(tarea.estado) }}
                </button>
              }
            }
          </article>
        }
      </div>
    }
  `,
  styles: `
    .cola { display: grid; gap: 14px; }
    .tarea { display: flex; align-items: center; justify-content: space-between; gap: 20px; }
    h2 { margin: 5px 0 10px; font-family: var(--serif); }
    .llegada { margin: 10px 0 0; color: var(--tenue); font-size: .85rem; }
    @media (max-width: 600px) {
      .tarea { align-items: stretch; flex-direction: column; padding: 20px; }
      .tarea .boton { width: 100%; }
    }
  `,
})
export class LimpiezaComponent implements OnInit {
  private readonly servicio = inject(LimpiezaService);
  private readonly destroyRef = inject(DestroyRef);
  readonly auth = inject(AuthService);
  readonly tareas = signal<TareaLimpieza[]>([]);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly actualizando = signal<string | null>(null);

  ngOnInit(): void {
    timer(0, 3000).pipe(
      exhaustMap(() => this.servicio.listar().pipe(
        tap((tareas) => {
          this.tareas.set(tareas);
          this.cargando.set(false);
          this.error.set(null);
        }),
        catchError((error) => {
          this.cargando.set(false);
          this.error.set(mensajeErrorApi(error, 'No se pudo actualizar la cola de limpieza.'));
          return EMPTY;
        }),
      )),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe();
  }

  siguiente(estado: EstadoLimpieza): EstadoLimpieza | undefined {
    return SIGUIENTE[estado];
  }

  etiqueta(estado: EstadoLimpieza): string {
    return ETIQUETAS[estado];
  }

  avanzar(tarea: TareaLimpieza, estado: EstadoLimpieza): void {
    if (this.actualizando() || !this.auth.tienePermiso('HABITACION_ESTADO_CAMBIAR')) return;
    this.actualizando.set(tarea.habitacionId);
    this.error.set(null);
    this.servicio.cambiarEstado(tarea.habitacionId, estado).subscribe({
      next: (actualizada) => {
        this.tareas.update((tareas) =>
          tareas.map((actual) => actual.habitacionId === actualizada.habitacionId ? actualizada : actual),
        );
        this.actualizando.set(null);
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo cambiar el estado de limpieza.'));
        this.actualizando.set(null);
      },
    });
  }
}
