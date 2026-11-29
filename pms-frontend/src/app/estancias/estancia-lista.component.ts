import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { Estancia, EstanciaService } from '../estancia.service';
import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

@Component({
  selector: 'app-estancia-lista',
  imports: [RouterLink, EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  template: `
    <app-encabezado-pagina etiqueta="Operación" titulo="Estancias"
      subtitulo="Llegadas registradas y folios activos o cerrados" />
    @if (error(); as mensaje) {
      <app-aviso tipo="error" aria-live="polite">{{ mensaje }}</app-aviso>
    }
    @if (cargando()) {
      <app-estado-vacio mensaje="Consultando estancias…" />
    } @else if (estancias().length === 0) {
      <app-estado-vacio mensaje="No hay estancias para mostrar." />
    } @else {
      <div class="panel tabla-contenedor">
        <table class="tabla">
          <thead><tr><th>Reserva</th><th>Habitación</th><th>Llegada</th><th>Folio</th><th>Saldo</th><th></th></tr></thead>
          <tbody>
            @for (estancia of estancias(); track estancia.id) {
              <tr>
                <td>{{ estancia.reserva.codigoConfirmacion }}</td>
                <td>{{ estancia.habitacion.numero }}</td>
                <td>{{ estancia.llegadaReal }}</td>
                <td><span class="pildora">{{ estancia.estadoFolio }}</span></td>
                <td>{{ estancia.saldo.toFixed(2) }}</td>
                <td><a [routerLink]="['/estancias', estancia.id]">Ver detalle</a></td>
              </tr>
            }
          </tbody>
        </table>
      </div>
    }
  `,
  styles: `
    .tabla-contenedor { overflow-x: auto; }
    td:last-child { white-space: nowrap; }
  `,
})
export class EstanciaListaComponent implements OnInit {
  private readonly servicio = inject(EstanciaService);
  readonly estancias = signal<Estancia[]>([]);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);

  ngOnInit(): void {
    this.servicio.listar().subscribe({
      next: (estancias) => {
        this.estancias.set(estancias);
        this.cargando.set(false);
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudieron cargar las estancias.'));
        this.cargando.set(false);
      },
    });
  }
}
