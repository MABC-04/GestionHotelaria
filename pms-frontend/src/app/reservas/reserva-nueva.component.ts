import { Component, OnInit, inject, signal } from '@angular/core';
import { ActivatedRoute, Router } from '@angular/router';

import { AuthService } from '../auth.service';
import { CrearReserva, ReservaService } from '../reserva.service';
import { AvisoComponent, EncabezadoPaginaComponent } from '../ui/ui';

const HUESPEDES = [
  { id: '00000000-0000-0000-0000-000000000601', nombre: 'Ana Torres' },
  { id: '00000000-0000-0000-0000-000000000602', nombre: 'Luis Pérez' },
  { id: '00000000-0000-0000-0000-000000000603', nombre: 'Marta Ruiz' },
];

@Component({
  selector: 'app-reserva-nueva',
  imports: [EncabezadoPaginaComponent, AvisoComponent],
  templateUrl: './reserva-nueva.component.html',
  styleUrl: './reserva-nueva.component.css',
})
export class ReservaNuevaComponent implements OnInit {
  private readonly ruta = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly servicio = inject(ReservaService);
  private readonly auth = inject(AuthService);

  readonly huespedes = HUESPEDES;
  readonly habitacionId = this.ruta.snapshot.queryParamMap.get('habitacion') ?? '';
  readonly habitacionNumero = this.ruta.snapshot.queryParamMap.get('numero') ?? '—';
  readonly desde = signal(this.ruta.snapshot.queryParamMap.get('desde') ?? '2026-11-20');
  readonly hasta = signal(this.ruta.snapshot.queryParamMap.get('hasta') ?? '2026-11-23');
  readonly titularId = signal(HUESPEDES[0].id);
  readonly adultos = signal('2');
  readonly ninos = signal('0');
  readonly descuento = signal('0');
  readonly garantia = signal('TARJETA');
  readonly justificacion = signal('');
  readonly enviando = signal(false);
  readonly error = signal<string | null>(null);

  requiereAprobacion(): boolean {
    return Number(this.descuento()) > 10;
  }

  ngOnInit(): void {
    if (!this.habitacionId) {
      this.error.set('Falta la habitación preseleccionada. Vuelve a Disponibilidad.');
    }
  }

  crear(): void {
    if (!this.habitacionId) return;
    const descuento = Number(this.descuento());
    const solicitud: CrearReserva = {
      habitacionId: this.habitacionId,
      fechaEntrada: this.desde(),
      fechaSalida: this.hasta(),
      titularId: this.titularId(),
      adultos: Number(this.adultos()),
      ninos: Number(this.ninos()),
      descuentoPorcentaje: descuento,
      tipoGarantia: this.garantia(),
    };
    if (descuento > 10) {
      solicitud.aprobacion = {
        aprobadoPor: this.auth.sesion()!.id,
        porcentajeAprobado: descuento,
        justificacion: this.justificacion(),
      };
    }

    this.enviando.set(true);
    this.error.set(null);
    this.servicio.crear(solicitud).subscribe({
      next: (reserva) => this.router.navigate(['/reservas', reserva.id]),
      error: (fallo: { error?: { mensaje?: string } }) => {
        this.error.set(fallo?.error?.mensaje ?? 'No se pudo crear la reserva.');
        this.enviando.set(false);
      },
    });
  }
}
