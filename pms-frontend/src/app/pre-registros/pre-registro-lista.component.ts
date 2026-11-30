import { Component, OnInit, inject, signal } from '@angular/core';

import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';
import { PreRegistroResumen, PreRegistroService } from './pre-registro.service';

@Component({
  selector: 'app-pre-registro-lista',
  imports: [EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  template: `
    <app-encabezado-pagina
      etiqueta="Operación"
      titulo="Pre-registros"
      subtitulo="Seguimiento de llegadas informadas por los huéspedes."
    />

    @if (error(); as mensaje) {
      <app-aviso tipo="error">{{ mensaje }}</app-aviso>
    }

    <section class="panel">
      <label class="campo filtro">
        <span>Estado</span>
        <select [value]="estado()" (change)="cambiarEstado($event)">
          <option value="">Todos</option>
          <option value="PENDIENTE">Pendiente</option>
          <option value="COMPLETADO">Completado</option>
        </select>
      </label>

      @if (cargando()) {
        <app-estado-vacio mensaje="Consultando pre-registros…" />
      } @else if (registros().length === 0) {
        <app-estado-vacio mensaje="No hay pre-registros para el filtro seleccionado." />
      } @else {
        <table class="tabla">
          <thead>
            <tr><th>Código</th><th>Entrada</th><th>Llegada estimada</th><th>Estado</th></tr>
          </thead>
          <tbody>
            @for (registro of registros(); track registro.id) {
              <tr>
                <td>{{ registro.codigoConfirmacion }}</td>
                <td>{{ registro.fechaEntrada }}</td>
                <td>{{ registro.llegadaEstimada ?? '—' }}</td>
                <td><span class="pildora">{{ registro.estado }}</span></td>
              </tr>
            }
          </tbody>
        </table>
      }
    </section>
  `,
  styles: `
    .filtro { max-width: 220px; margin-bottom: 16px; }
  `,
})
export class PreRegistroListaComponent implements OnInit {
  private readonly servicio = inject(PreRegistroService);

  readonly registros = signal<PreRegistroResumen[]>([]);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly estado = signal('');

  ngOnInit(): void {
    this.cargar();
  }

  cambiarEstado(evento: Event): void {
    this.estado.set((evento.target as HTMLSelectElement).value);
    this.cargar();
  }

  cargar(): void {
    this.cargando.set(true);
    this.error.set(null);
    this.servicio.listar(this.estado() || undefined).subscribe({
      next: (registros) => {
        this.registros.set(registros);
        this.cargando.set(false);
      },
      error: (fallo: unknown) => {
        this.error.set(mensajeErrorApi(fallo, 'No se pudieron consultar los pre-registros.'));
        this.cargando.set(false);
      },
    });
  }
}
