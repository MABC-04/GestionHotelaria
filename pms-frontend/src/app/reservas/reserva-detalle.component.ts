import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { ReservaDetalle, ReservaService } from '../reserva.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent, TarjetaDatoComponent } from '../ui/ui';

@Component({
  selector: 'app-reserva-detalle',
  imports: [RouterLink, EncabezadoPaginaComponent, TarjetaDatoComponent, AvisoComponent, EstadoVacioComponent],
  templateUrl: './reserva-detalle.component.html',
  styleUrl: './reserva-detalle.component.css',
})
export class ReservaDetalleComponent implements OnInit {
  private readonly ruta = inject(ActivatedRoute);
  private readonly servicio = inject(ReservaService);

  readonly id = this.ruta.snapshot.paramMap.get('id') ?? '';
  readonly reserva = signal<ReservaDetalle | null>(null);
  readonly cargando = signal(true);
  readonly error = signal<string | null>(null);
  readonly cancelada = signal(false);
  readonly cargo = signal<number | null>(null);

  ngOnInit(): void {
    this.cargar();
  }

  cargar(): void {
    this.servicio.obtener(this.id).subscribe({
      next: (respuesta) => {
        this.reserva.set(respuesta);
        this.cargando.set(false);
      },
      error: () => {
        this.error.set('No se pudo cargar la ficha de la reserva.');
        this.cargando.set(false);
      },
    });
  }

  cargoTexto(): string {
    return (this.cargo() ?? 0).toFixed(2);
  }

  cancelar(): void {
    const motivo = window.prompt('Motivo de la cancelación', 'Cambio de planes');
    if (motivo === null) return;
    this.servicio.cancelar(this.id, motivo).subscribe({
      next: (respuesta) => {
        this.cancelada.set(true);
        this.cargo.set(respuesta.cargo);
        this.cargar();
      },
      error: (fallo: { error?: { mensaje?: string } }) => {
        this.error.set(fallo?.error?.mensaje ?? 'No se pudo cancelar la reserva.');
      },
    });
  }
}
