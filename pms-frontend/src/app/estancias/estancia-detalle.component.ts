import { Component, DestroyRef, OnInit, computed, inject, signal } from '@angular/core';
import type { WritableSignal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { EMPTY, Subject, catchError, exhaustMap, finalize, merge, of, skip, timer } from 'rxjs';

import { AuthService } from '../auth.service';
import { Estancia, EstanciaService, MetodoPago } from '../estancia.service';
import { mensajeErrorApi } from '../error-api';
import { Comprobante, FolioService, NuevoCargo, NuevoPago } from '../folio.service';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent, TarjetaDatoComponent } from '../ui/ui';

interface Intento<T> {
  huella: string;
  solicitud: T;
}

@Component({
  selector: 'app-estancia-detalle',
  imports: [RouterLink, EncabezadoPaginaComponent, AvisoComponent, EstadoVacioComponent, TarjetaDatoComponent],
  templateUrl: './estancia-detalle.component.html',
  styleUrl: './estancia-detalle.component.css',
})
export class EstanciaDetalleComponent implements OnInit {
  private readonly ruta = inject(ActivatedRoute);
  private readonly estancias = inject(EstanciaService);
  private readonly folios = inject(FolioService);
  private readonly destroyRef = inject(DestroyRef);
  readonly auth = inject(AuthService);

  readonly id = this.ruta.snapshot.paramMap.get('id') ?? '';
  readonly estancia = signal<Estancia | null>(null);
  readonly comprobante = signal<Comprobante | null>(null);
  readonly cargando = signal(true);
  readonly enviando = signal(false);
  readonly error = signal<string | null>(null);
  readonly exito = signal<string | null>(null);

  readonly conceptoCargo = signal('');
  readonly montoCargo = signal('');
  readonly metodoPago = signal<MetodoPago>('EFECTIVO');
  readonly montoPago = signal('');
  readonly referenciaPago = signal('');
  readonly motivoSalidaTardia = signal('');
  readonly motivoSaldoPendiente = signal('');

  readonly totalCargos = computed(() =>
    this.estancia()?.movimientos
      .filter((movimiento) => movimiento.tipo === 'CARGO')
      .reduce((total, movimiento) => total + movimiento.monto, 0) ?? 0,
  );
  readonly totalPagos = computed(() =>
    this.estancia()?.movimientos
      .filter((movimiento) => movimiento.tipo === 'PAGO')
      .reduce((total, movimiento) => total + movimiento.monto, 0) ?? 0,
  );

  private intentoCargo: Intento<NuevoCargo> | null = null;
  private intentoPago: Intento<NuevoPago> | null = null;
  private readonly recargasInmediatas = new Subject<void>();
  private cargaEnCurso = false;
  private recargaPendiente = false;

  ngOnInit(): void {
    merge(
      of(undefined),
      timer(0, 3000).pipe(skip(1)),
      this.recargasInmediatas,
    ).pipe(
      exhaustMap(() => {
        this.cargaEnCurso = true;
        return this.estancias.obtener(this.id).pipe(
          catchError((error) => {
            this.error.set(mensajeErrorApi(error, 'No se pudo cargar la estancia.'));
            return EMPTY;
          }),
          finalize(() => {
            this.cargando.set(false);
            this.cargaEnCurso = false;
            if (this.recargaPendiente) {
              this.recargaPendiente = false;
              queueMicrotask(() => this.recargasInmediatas.next());
            }
          }),
        );
      }),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((estancia) => this.estancia.set(estancia));
  }

  actualizar<T extends string>(senal: WritableSignal<T>, evento: Event): void {
    senal.set((evento.target as HTMLInputElement | HTMLSelectElement).value as T);
  }

  cargar(): void {
    if (this.cargaEnCurso) {
      this.recargaPendiente = true;
      return;
    }
    this.recargasInmediatas.next();
  }

  registrarCargo(): void {
    const estancia = this.estancia();
    const base = { concepto: this.conceptoCargo().trim(), monto: Number(this.montoCargo()) };
    if (!estancia || !base.concepto || !(base.monto > 0) || this.enviando()) return;
    const huella = JSON.stringify(base);
    const solicitud = this.intentoCargo?.huella === huella
      ? this.intentoCargo.solicitud
      : { ...base, operacionId: crypto.randomUUID() };
    this.intentoCargo = { huella, solicitud };
    this.enviarMovimiento(
      this.folios.cargo(estancia.folioId, solicitud),
      'Cargo registrado.',
      () => {
        this.conceptoCargo.set('');
        this.montoCargo.set('');
        this.intentoCargo = null;
      },
    );
  }

  registrarPago(): void {
    const estancia = this.estancia();
    const referencia = this.referenciaPago().trim();
    const base = {
      metodo: this.metodoPago(),
      monto: Number(this.montoPago()),
      ...(referencia ? { referencia } : {}),
    };
    if (!estancia || !(base.monto > 0) || this.enviando()) return;
    const huella = JSON.stringify(base);
    const solicitud = this.intentoPago?.huella === huella
      ? this.intentoPago.solicitud
      : { ...base, operacionId: crypto.randomUUID() };
    this.intentoPago = { huella, solicitud };
    this.enviarMovimiento(
      this.folios.pago(estancia.folioId, solicitud),
      'Pago registrado.',
      () => {
        this.montoPago.set('');
        this.referenciaPago.set('');
        this.intentoPago = null;
      },
    );
  }

  checkOut(): void {
    if (this.enviando()) return;
    this.enviando.set(true);
    this.limpiarMensajes();
    this.estancias.checkOut(this.id, {
      motivoSalidaTardia: this.valorOpcional(this.motivoSalidaTardia()),
      motivoSaldoPendiente: this.valorOpcional(this.motivoSaldoPendiente()),
    }).subscribe({
      next: (estancia) => {
        this.estancia.set(estancia);
        this.enviando.set(false);
        this.exito.set('Check-out registrado.');
        if (this.auth.tienePermiso('FOLIO_LEER')) this.verComprobante();
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo registrar el check-out.'));
        this.enviando.set(false);
      },
    });
  }

  verComprobante(): void {
    const estancia = this.estancia();
    if (!estancia) return;
    this.folios.comprobante(estancia.folioId).subscribe({
      next: (comprobante) => this.comprobante.set(comprobante),
      error: (error) => this.error.set(mensajeErrorApi(error, 'No se pudo obtener el comprobante interno.')),
    });
  }

  imprimir(): void {
    window.print();
  }

  private enviarMovimiento(
    peticion: ReturnType<FolioService['cargo']>,
    mensaje: string,
    alCompletar: () => void,
  ): void {
    this.enviando.set(true);
    this.limpiarMensajes();
    peticion.subscribe({
      next: () => {
        alCompletar();
        this.enviando.set(false);
        this.exito.set(mensaje);
        this.cargar();
      },
      error: (error) => {
        this.error.set(mensajeErrorApi(error, 'No se pudo registrar el movimiento.'));
        this.enviando.set(false);
      },
    });
  }

  private limpiarMensajes(): void {
    this.error.set(null);
    this.exito.set(null);
  }

  private valorOpcional(valor: string): string | null {
    return valor.trim() || null;
  }
}
