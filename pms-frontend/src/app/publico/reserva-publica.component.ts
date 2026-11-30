import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { EMPTY, catchError, exhaustMap, forkJoin, map, take, timer } from 'rxjs';

import { mensajeErrorApi } from '../error-api';
import { AvisoComponent, EncabezadoPaginaComponent, EstadoVacioComponent } from '../ui/ui';
import {
  guardarClaveCheckout,
  guardarCredencialesReserva,
  leerClaveCheckout,
  leerCredencialesReserva,
  limpiarCredencialesReserva,
  olvidarCredencialPago,
} from './credenciales-reserva';
import { NavegacionExternaService } from './navegacion-externa.service';
import {
  BusquedaPublica,
  DisponibilidadPublica,
  EstadoReservaPublica,
  OpcionPublica,
  PublicoService,
  RetencionPublica,
} from './publico.service';

type Paso = 'busqueda' | 'datos' | 'pago';

interface Alternativa {
  entrada: string;
  salida: string;
  opciones: OpcionPublica[];
}

const MILIS_DIA = 86_400_000;
const ESTADOS_TERMINALES = new Set(['CONFIRMADA', 'EXPIRADA', 'CANCELADA', 'RECHAZADA', 'NO_SHOW']);

function iso(fecha: Date): string {
  return fecha.toISOString().slice(0, 10);
}

function sumarDias(fecha: string, dias: number): string {
  const [anio, mes, dia] = fecha.split('-').map(Number);
  return iso(new Date(Date.UTC(anio, mes - 1, dia + dias)));
}

function noches(entrada: string, salida: string): number {
  return Math.round((Date.parse(salida) - Date.parse(entrada)) / MILIS_DIA);
}

@Component({
  selector: 'app-reserva-publica',
  imports: [
    ReactiveFormsModule,
    RouterLink,
    EncabezadoPaginaComponent,
    AvisoComponent,
    EstadoVacioComponent,
  ],
  templateUrl: './reserva-publica.component.html',
  styleUrl: './reserva-publica.component.css',
})
export class ReservaPublicaComponent implements OnInit {
  private readonly servicio = inject(PublicoService);
  private readonly fb = inject(FormBuilder);
  private readonly navegador = inject(NavegacionExternaService);
  private readonly destroyRef = inject(DestroyRef);

  readonly paso = signal<Paso>('busqueda');
  readonly disponibilidad = signal<DisponibilidadPublica | null>(null);
  readonly alternativas = signal<Alternativa[]>([]);
  readonly cargando = signal(false);
  readonly creandoSesion = signal(false);
  readonly error = signal<string | null>(null);
  readonly exito = signal<string | null>(null);
  readonly retencion = signal<RetencionPublica | null>(null);
  readonly segundosRestantes = signal(0);
  readonly opcionElegida = signal<OpcionPublica | null>(null);
  readonly credenciales = signal(leerCredencialesReserva());
  readonly totalReserva = signal<number | null>(null);
  readonly monedaReserva = signal('USD');
  readonly estadoReserva = signal<EstadoReservaPublica | null>(null);
  readonly consultandoEstado = signal(false);
  readonly pagando = signal(false);
  readonly creandoReserva = signal(false);

  readonly busqueda = this.fb.nonNullable.group({
    fechaEntrada: [sumarDias(iso(new Date()), 1), Validators.required],
    fechaSalida: [sumarDias(iso(new Date()), 3), Validators.required],
    adultos: [2, [Validators.required, Validators.min(1), Validators.max(20)]],
    ninos: [0, [Validators.required, Validators.min(0), Validators.max(20)]],
  });

  readonly huesped = this.fb.nonNullable.group({
    nombre: ['', [Validators.required, Validators.maxLength(120)]],
    correo: ['', [Validators.required, Validators.email, Validators.maxLength(160)]],
    telefono: ['', [Validators.maxLength(40)]],
    aceptaTratamientoDatos: [false, Validators.requiredTrue],
    aceptaComunicaciones: [false],
  });

  private tokenSesion: string | null = null;
  private claveRetencion = '';
  private claveReserva = '';
  private claveCheckout = leerClaveCheckout();
  private segundosServidor = 0;
  private registradoEn = 0;
  private consultaVencimiento = false;
  private consultandoVencimiento = false;
  private entregada = false;

  ngOnInit(): void {
    timer(1000, 1000)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe(() => this.actualizarCuentaRegresiva());

    timer(10_000, 10_000)
      .pipe(
        exhaustMap(() => {
          if (!this.tokenSesion || this.paso() !== 'datos' || this.retencion()?.estado !== 'ACTIVA') {
            return EMPTY;
          }
          return this.servicio.retencionActual(this.tokenSesion).pipe(catchError(() => EMPTY));
        }),
        takeUntilDestroyed(this.destroyRef),
      )
      .subscribe((retencion) => this.aplicarRetencion(retencion));

    this.destroyRef.onDestroy(() => this.liberarAlSalir());

    const credenciales = this.credenciales();
    if (credenciales) {
      this.paso.set('pago');
      this.consultarEstado();
    }
  }

  buscar(): void {
    if (this.busqueda.invalid) {
      this.busqueda.markAllAsTouched();
      this.error.set('Completa fechas y ocupantes válidos.');
      return;
    }
    const valor = this.busqueda.getRawValue();
    if (valor.fechaSalida <= valor.fechaEntrada) {
      this.error.set('La fecha de salida debe ser posterior a la de entrada.');
      return;
    }
    this.cargando.set(true);
    this.error.set(null);
    this.exito.set(null);
    this.alternativas.set([]);
    const solicitud = this.solicitudBusqueda();
    this.servicio.disponibilidad(solicitud).subscribe({
      next: (respuesta) => {
        this.disponibilidad.set(respuesta);
        this.cargando.set(false);
        if (respuesta.opciones.length === 0) this.buscarAlternativas(solicitud);
      },
      error: (fallo: unknown) => {
        this.disponibilidad.set(null);
        this.cargando.set(false);
        this.error.set(mensajeErrorApi(fallo, 'No se pudo consultar la disponibilidad.'));
      },
    });
  }

  elegir(opcion: OpcionPublica, entrada = this.disponibilidad()?.fechaEntrada,
    salida = this.disponibilidad()?.fechaSalida): void {
    if (!entrada || !salida || this.creandoSesion()) return;
    this.creandoSesion.set(true);
    this.error.set(null);
    this.exito.set(null);
    this.opcionElegida.set(opcion);
    this.entregada = false;
    this.retencion.set(null);
    this.tokenSesion = null;
    this.claveRetencion = crypto.randomUUID();
    this.claveReserva = '';
    this.claveCheckout = '';
    limpiarCredencialesReserva();
    const solicitud: BusquedaPublica = {
      ...this.solicitudBusqueda(),
      fechaEntrada: entrada,
      fechaSalida: salida,
      tipoCodigo: opcion.tipoCodigo,
    };
    this.servicio.crearSesion(solicitud).subscribe({
      next: (sesion) => {
        this.tokenSesion = sesion.token;
        this.creandoSesion.set(false);
        this.paso.set('datos');
        this.aplicarRetencion(sesion.retencion);
      },
      error: (fallo: unknown) => {
        this.creandoSesion.set(false);
        this.opcionElegida.set(null);
        this.error.set(mensajeErrorApi(fallo, 'No se pudo retener la habitación.'));
        if (fallo instanceof HttpErrorResponse && fallo.status === 409) {
          this.buscar();
        }
      },
    });
  }

  usarAlternativa(alternativa: Alternativa, opcion: OpcionPublica): void {
    this.disponibilidad.set({
      fechaEntrada: alternativa.entrada,
      fechaSalida: alternativa.salida,
      noches: noches(alternativa.entrada, alternativa.salida),
      opciones: alternativa.opciones,
    });
    this.busqueda.patchValue({
      fechaEntrada: alternativa.entrada,
      fechaSalida: alternativa.salida,
    });
    this.elegir(opcion);
  }

  cambiarFechas(): void {
    if (!this.creandoSesion()) this.error.set(null);
  }

  crearReserva(): void {
    if (this.huesped.invalid) {
      this.huesped.markAllAsTouched();
      this.error.set('Revisa los datos del huésped y acepta el tratamiento de datos.');
      return;
    }
    if (!this.tokenSesion || this.retencion()?.estado !== 'ACTIVA' || this.segundosRestantes() <= 0) {
      this.error.set('La retención expiró. Vuelve a buscar disponibilidad.');
      return;
    }
    if (this.creandoReserva()) return;
    this.creandoReserva.set(true);
    this.error.set(null);
    this.claveReserva ||= crypto.randomUUID();
    const valor = this.huesped.getRawValue();
    this.servicio.crearReserva(this.tokenSesion, this.claveReserva, {
      nombre: valor.nombre.trim(),
      correo: valor.correo.trim(),
      telefono: valor.telefono.trim() || null,
      adultos: this.busqueda.controls.adultos.value,
      ninos: this.busqueda.controls.ninos.value,
      aceptaTratamientoDatos: valor.aceptaTratamientoDatos,
      aceptaComunicaciones: valor.aceptaComunicaciones,
    }).subscribe({
      next: (reserva) => {
        this.entregada = true;
        this.creandoReserva.set(false);
        this.tokenSesion = null;
        this.retencion.set(null);
        this.totalReserva.set(reserva.total);
        this.monedaReserva.set(reserva.moneda);
        this.credenciales.set({
          pago: reserva.credencialPago,
          consulta: reserva.credencialConsulta,
        });
        guardarCredencialesReserva(this.credenciales()!);
        this.paso.set('pago');
        this.exito.set('Reserva creada. Completa el pago para confirmarla.');
        this.consultarEstado();
      },
      error: (fallo: unknown) => {
        this.creandoReserva.set(false);
        const codigo = fallo instanceof HttpErrorResponse
          ? (fallo.error as { codigo?: string } | null)?.codigo
          : undefined;
        if (codigo === 'RESULTADO_IDEMPOTENTE_NO_REVELABLE') {
          this.error.set(
            'La reserva ya fue creada y sus credenciales se entregaron una sola vez. Inicia una nueva búsqueda.',
          );
        } else if (fallo instanceof HttpErrorResponse && fallo.status === 401) {
          this.tokenSesion = null;
          this.retencion.set(null);
          this.paso.set('busqueda');
          this.error.set('La sesión de reserva venció. Vuelve a buscar disponibilidad.');
        } else if (fallo instanceof HttpErrorResponse && fallo.status === 409) {
          this.error.set(mensajeErrorApi(fallo, 'La retención venció o el inventario cambió.'));
        } else if (fallo instanceof HttpErrorResponse && fallo.status === 0) {
          this.error.set('No se pudo confirmar la creación. Puedes reintentar con la misma operación.');
        } else {
          this.claveReserva = '';
          this.error.set(mensajeErrorApi(fallo, 'No se pudo crear la reserva.'));
        }
      },
    });
  }

  pagar(): void {
    const credenciales = this.credenciales();
    if (!credenciales?.pago || this.pagando()) return;
    this.pagando.set(true);
    this.error.set(null);
    if (!this.claveCheckout) {
      this.claveCheckout = crypto.randomUUID();
      guardarClaveCheckout(this.claveCheckout);
    }
    this.servicio.crearCheckout(credenciales.pago, this.claveCheckout).subscribe({
      next: (checkout) => {
        this.pagando.set(false);
        if (!checkout.urlCheckout) {
          this.error.set('El proveedor no devolvió una dirección de pago.');
          return;
        }
        this.navegador.ir(checkout.urlCheckout);
      },
      error: (fallo: unknown) => {
        this.pagando.set(false);
        const codigo = fallo instanceof HttpErrorResponse
          ? (fallo.error as { codigo?: string } | null)?.codigo
          : undefined;
        if (codigo === 'RESULTADO_IDEMPOTENTE_NO_REVELABLE') {
          this.error.set('El pago ya fue iniciado. Consulta el estado de la reserva antes de reintentar.');
          return;
        }
        this.error.set(mensajePublico(fallo, 'No se pudo iniciar el pago.'));
      },
    });
  }

  consultarEstado(): void {
    const credenciales = this.credenciales();
    if (!credenciales || this.consultandoEstado()) return;
    this.consultandoEstado.set(true);
    this.servicio.estadoReserva(credenciales.consulta).subscribe({
      next: (estado) => {
        this.estadoReserva.set(estado);
        this.consultandoEstado.set(false);
        if (ESTADOS_TERMINALES.has(estado.estado)) {
          olvidarCredencialPago();
          this.credenciales.set({ pago: '', consulta: credenciales.consulta });
        }
      },
      error: (fallo: unknown) => {
        this.consultandoEstado.set(false);
        this.error.set(mensajePublico(fallo, 'No se pudo consultar el estado de la reserva.'));
      },
    });
  }

  nuevaBusqueda(): void {
    this.liberarAlSalir();
    limpiarCredencialesReserva();
    this.claveReserva = '';
    this.claveCheckout = '';
    this.credenciales.set(null);
    this.estadoReserva.set(null);
    this.disponibilidad.set(null);
    this.alternativas.set([]);
    this.totalReserva.set(null);
    this.opcionElegida.set(null);
    this.retencion.set(null);
    this.tokenSesion = null;
    this.segundosRestantes.set(0);
    this.entregada = false;
    this.paso.set('busqueda');
    this.exito.set(null);
    this.error.set(null);
  }

  cuentaRegresiva(): string {
    const segundos = this.segundosRestantes();
    const minutos = Math.floor(segundos / 60);
    return `${minutos}:${String(segundos % 60).padStart(2, '0')}`;
  }

  importe(valor: number | null, moneda = this.monedaReserva()): string {
    return valor === null ? '—' : `${valor.toFixed(2)} ${moneda}`;
  }

  estadoPagoTexto(): string {
    const estado = this.estadoReserva()?.estado;
    return switchEstado(estado);
  }

  mensajeValidacion(campo: 'nombre' | 'correo' | 'aceptaTratamientoDatos'): string | null {
    const control = this.huesped.controls[campo];
    if (!control.invalid || !(control.touched || control.dirty)) return null;
    if (campo === 'nombre') return 'Indica el nombre del huésped.';
    if (campo === 'correo') return 'Usa un correo válido.';
    return 'Debes aceptar el tratamiento de datos para continuar.';
  }

  private solicitudBusqueda(): BusquedaPublica {
    const valor = this.busqueda.getRawValue();
    return {
      fechaEntrada: valor.fechaEntrada,
      fechaSalida: valor.fechaSalida,
      adultos: Number(valor.adultos),
      ninos: Number(valor.ninos),
    };
  }

  private buscarAlternativas(solicitud: BusquedaPublica): void {
    const estancia = noches(solicitud.fechaEntrada, solicitud.fechaSalida);
    const desplazamientos = [-3, -2, -1, 1, 2, 3];
    const consultas = desplazamientos.map((dias) => {
      const entrada = sumarDias(solicitud.fechaEntrada, dias);
      const salida = sumarDias(entrada, estancia);
      return this.servicio.disponibilidad({ ...solicitud, fechaEntrada: entrada, fechaSalida: salida }).pipe(
        map((respuesta) => ({ entrada, salida, opciones: respuesta.opciones })),
        catchError(() => EMPTY),
      );
    });
    forkJoin(consultas).pipe(take(1)).subscribe({
      next: (resultados) => this.alternativas.set(resultados.filter((item) => item.opciones.length > 0)),
      error: () => this.alternativas.set([]),
    });
  }

  private aplicarRetencion(retencion: RetencionPublica): void {
    this.retencion.set(retencion);
    this.segundosServidor = Math.max(0, retencion.segundosRestantes);
    this.registradoEn = Date.now();
    this.segundosRestantes.set(this.segundosServidor);
    this.consultaVencimiento = false;
    if (retencion.estado !== 'ACTIVA') {
      this.error.set('La retención ya no está activa. Vuelve a consultar disponibilidad.');
      this.paso.set('busqueda');
    }
  }

  private actualizarCuentaRegresiva(): void {
    if (!this.retencion() || this.paso() !== 'datos') return;
    const transcurridos = Math.floor((Date.now() - this.registradoEn) / 1000);
    this.segundosRestantes.set(Math.max(0, this.segundosServidor - transcurridos));
    if (this.segundosRestantes() === 0 && !this.consultaVencimiento && !this.consultandoVencimiento) {
      this.consultaVencimiento = true;
      this.consultandoVencimiento = true;
      this.servicio.retencionActual(this.tokenSesion ?? '').pipe(take(1)).subscribe({
        next: (retencion) => {
          this.consultandoVencimiento = false;
          this.aplicarRetencion(retencion);
          if (retencion.estado === 'ACTIVA' && retencion.segundosRestantes > 0) {
            this.exito.set('El servidor extendió la retención.');
          }
        },
        error: () => {
          this.consultandoVencimiento = false;
          this.error.set('La retención expiró. Vuelve a buscar disponibilidad.');
          this.paso.set('busqueda');
        },
      });
    }
  }

  private liberarAlSalir(): void {
    if (this.entregada || !this.tokenSesion || this.retencion()?.estado !== 'ACTIVA') return;
    this.servicio.liberarRetencion(this.tokenSesion, this.claveRetencion || crypto.randomUUID())
      .pipe(take(1))
      .subscribe({ error: () => undefined });
  }
}

function mensajePublico(fallo: unknown, alternativa: string): string {
  if (fallo instanceof HttpErrorResponse && fallo.status === 401) {
    return 'La credencial pública venció o no es válida. Vuelve a iniciar la reserva.';
  }
  return mensajeErrorApi(fallo, alternativa);
}

function switchEstado(estado: string | undefined): string {
  switch (estado) {
    case 'CONFIRMADA':
      return 'Pago verificado y reserva confirmada';
    case 'PENDIENTE':
      return 'Pago pendiente de verificación';
    case 'EXPIRADA':
      return 'Reserva expirada sin confirmación de pago';
    case 'CANCELADA':
      return 'Reserva cancelada';
    case 'RECHAZADA':
      return 'Pago rechazado; la reserva no se confirmó';
    case 'NO_SHOW':
      return 'No-show registrado';
    default:
      return 'Consultando estado…';
  }
}
