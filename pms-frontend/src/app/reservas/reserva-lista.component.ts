import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { ReservaResumen, ReservaService } from '../reserva.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';

@Component({
  selector: 'app-reserva-lista',
  imports: [RouterLink, EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './reserva-lista.component.html',
  styleUrl: './reserva-lista.component.css',
})
export class ReservaListaComponent implements OnInit {
  private readonly servicio = inject(ReservaService);

  readonly reservas = signal<ReservaResumen[]>([]);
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
    this.servicio.listar(undefined, undefined, this.estado() || undefined).subscribe({
      next: (respuesta) => {
        this.reservas.set(respuesta);
        this.cargando.set(false);
      },
      error: () => {
        this.error.set('No se pudo cargar el listado de reservas.');
        this.cargando.set(false);
      },
    });
  }
}
