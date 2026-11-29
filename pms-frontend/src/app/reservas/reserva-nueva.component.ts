import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { EMPTY, catchError, exhaustMap, take, timer } from 'rxjs';

import { AuthService } from '../auth.service';
import { mensajeErrorApi } from '../error-api';
import { CrearReserva, ReservaService } from '../reserva.service';
import { Retencion, RetencionService } from '../retencion.service';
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
  private readonly retenciones = inject(RetencionService);
  private readonly auth = inject(AuthService);
  private readonly destroyRef = inject(DestroyRef);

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
  readonly retencion = signal<Retencion | null>(null);
  readonly estadoRetencion = signal<'inicial' | 'cargando' | 'activa' | 'conflicto' | 'expirada' | 'error'>('inicial');
  readonly segundosRestantes = signal(0);
  readonly rangoRetenido = signal<{ desde: string; hasta: string } | null>(null);
  readonly rangoModificado = computed(() => {
    const rango = this.rangoRetenido();
    return !!rango && (rango.desde !== this.desde() || rango.hasta !== this.hasta());
  });
  readonly puedeCrear = computed(() =>
    this.estadoRetencion() === 'activa'
      && this.retencion()?.estado === 'ACTIVA'
      && !this.rangoModificado()
      && this.segundosRestantes() > 0
      && !this.enviando(),
  );

  private operacionId: string | null = null;
  private segundosServidor = 0;
  private segundosRegistradosEn = 0;
  private entregada = false;
  private generacionRetencion = 0;

  requiereAprobacion(): boolean {
    return Number(this.descuento()) > 10;
  }

  ngOnInit(): void {
    if (!this.habitacionId) {
      this.error.set('Falta la habitación preseleccionada. Vuelve a Disponibilidad.');
      this.estadoRetencion.set('error');
      return;
    }

    timer(1000, 1000).pipe(
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(() => this.actualizarCuentaRegresiva());

    timer(3000, 3000).pipe(
      exhaustMap(() => {
        const retencion = this.retencion();
        if (!retencion || retencion.estado !== 'ACTIVA') return EMPTY;
        const idConsultado = retencion.id;
        return this.retenciones.obtener(idConsultado).pipe(
          catchError(() => EMPTY),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((retencion) => {
      if (this.retencion()?.id === retencion.id) this.aplicarRetencion(retencion);
    });

    this.destroyRef.onDestroy(() => this.liberarAlSalir());
    this.iniciarRetencion();
  }

  crear(): void {
    const retencion = this.retencion();
    if (!this.habitacionId || !retencion || !this.puedeCrear()) return;
    const descuento = Number(this.descuento());
    const solicitud: CrearReserva = {
      retencionId: retencion.id,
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
      next: (reserva) => {
        this.entregada = true;
        this.router.navigate(['/reservas', reserva.id]);
      },
      error: (fallo: unknown) => {
        this.error.set(mensajeErrorApi(fallo, 'No se pudo crear la reserva.'));
        this.enviando.set(false);
        if (fallo instanceof HttpErrorResponse && (fallo.status === 0 || fallo.status === 409)) {
          this.comprobarRetencionTrasError(retencion.id);
        }
      },
    });
  }

  cambiarDesde(evento: Event): void {
    this.desde.set((evento.target as HTMLInputElement).value);
  }

  cambiarHasta(evento: Event): void {
    this.hasta.set((evento.target as HTMLInputElement).value);
  }

  actualizarRetencion(): void {
    if (!this.fechasValidas()) {
      this.error.set('La fecha de salida debe ser posterior a la fecha de entrada.');
      return;
    }
    if (this.estadoRetencion() === 'cargando') return;

    const anterior = this.retencion();
    this.generacionRetencion++;
    this.retencion.set(null);
    this.rangoRetenido.set(null);
    this.segundosRestantes.set(0);
    this.operacionId = null;
    this.estadoRetencion.set('cargando');
    this.error.set(null);

    if (anterior?.estado === 'ACTIVA') {
      this.retenciones.liberar(anterior.id).pipe(take(1)).subscribe({
        next: () => this.iniciarRetencion(),
        error: () => this.iniciarRetencion(),
      });
      return;
    }
    this.iniciarRetencion();
  }

  reintentarRetencion(): void {
    this.iniciarRetencion();
  }

  volverADisponibilidad(): void {
    this.router.navigate(['/disponibilidad'], {
      queryParams: { desde: this.desde(), hasta: this.hasta() },
    });
  }

  cuentaRegresiva(): string {
    const segundos = this.segundosRestantes();
    const minutos = Math.floor(segundos / 60);
    return `${minutos}:${String(segundos % 60).padStart(2, '0')}`;
  }

  private iniciarRetencion(): void {
    if (!this.habitacionId || !this.fechasValidas()) {
      this.estadoRetencion.set('error');
      this.error.set('Selecciona un rango de fechas válido para retener la habitación.');
      return;
    }

    const generacion = ++this.generacionRetencion;
    this.operacionId ??= crypto.randomUUID();
    this.estadoRetencion.set('cargando');
    this.error.set(null);
    this.retenciones.crear({
      operacionId: this.operacionId,
      habitacionId: this.habitacionId,
      fechaEntrada: this.desde(),
      fechaSalida: this.hasta(),
    }).pipe(take(1)).subscribe({
      next: (retencion) => {
        if (generacion !== this.generacionRetencion) return;
        this.aplicarRetencion(retencion);
      },
      error: (fallo: unknown) => {
        if (generacion !== this.generacionRetencion) return;
        if (!(fallo instanceof HttpErrorResponse) || fallo.status !== 0) this.operacionId = null;
        this.estadoRetencion.set(fallo instanceof HttpErrorResponse && fallo.status === 409 ? 'conflicto' : 'error');
        this.error.set(mensajeErrorApi(fallo, 'No se pudo retener la habitación.'));
      },
    });
  }

  private aplicarRetencion(retencion: Retencion): void {
    this.retencion.set(retencion);
    this.rangoRetenido.set({ desde: retencion.fechaEntrada, hasta: retencion.fechaSalida });
    this.segundosServidor = Math.max(0, retencion.segundosRestantes);
    this.segundosRegistradosEn = Date.now();
    this.segundosRestantes.set(this.segundosServidor);

    if (retencion.estado === 'ACTIVA') {
      this.estadoRetencion.set('activa');
      return;
    }
    if (retencion.estado === 'CONSUMIDA' && retencion.reservaId) {
      this.entregada = true;
      this.router.navigate(['/reservas', retencion.reservaId]);
      return;
    }
    if (retencion.estado === 'EXPIRADA') {
      this.operacionId = null;
      this.estadoRetencion.set('expirada');
      this.error.set('La retención expiró. Solicita una nueva para continuar.');
      return;
    }
    this.operacionId = null;
    this.estadoRetencion.set('conflicto');
    this.error.set('La retención ya no está activa. Vuelve a intentarlo o consulta disponibilidad.');
  }

  private actualizarCuentaRegresiva(): void {
    if (this.estadoRetencion() !== 'activa') return;
    const transcurridos = Math.floor((Date.now() - this.segundosRegistradosEn) / 1000);
    this.segundosRestantes.set(Math.max(0, this.segundosServidor - transcurridos));
  }

  private comprobarRetencionTrasError(id: string): void {
    this.retenciones.obtener(id).pipe(take(1)).subscribe({
      next: (retencion) => {
        if (this.retencion()?.id !== id) return;
        this.aplicarRetencion(retencion);
        if (retencion.estado === 'ACTIVA') {
          this.error.set('La reserva no se creó, pero la retención sigue activa. Puedes volver a intentarlo.');
        }
      },
      error: (fallo: unknown) => {
        this.estadoRetencion.set('error');
        this.error.set(mensajeErrorApi(fallo, 'No se pudo comprobar el estado de la retención.'));
      },
    });
  }

  private fechasValidas(): boolean {
    return !!this.desde() && !!this.hasta() && this.desde() < this.hasta();
  }

  private liberarAlSalir(): void {
    const retencion = this.retencion();
    if (this.entregada || retencion?.estado !== 'ACTIVA') return;
    this.retenciones.liberar(retencion.id).pipe(take(1)).subscribe({ error: () => undefined });
  }
}
