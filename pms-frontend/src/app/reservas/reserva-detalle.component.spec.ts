import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { AuthService } from '../auth.service';
import { ReservaDetalleComponent } from './reserva-detalle.component';

describe('ReservaDetalleComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [ReservaDetalleComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'reserva-1' }) } },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function responderReserva(estado: string): void {
    http.expectOne('/api/reservas/reserva-1').flush({
      id: 'reserva-1',
      codigoConfirmacion: 'ABC12345',
      fechaEntrada: '2026-11-20',
      fechaSalida: '2026-11-23',
      estado,
      titular: 'Ana Torres',
      habitacion: '101',
      adultos: 2,
      ninos: 0,
      descuentoPorcentaje: 0,
      total: 348,
      tipoGarantia: 'TARJETA',
      horaLimiteLlegada: null,
      politicaCancelacion: 'MODERADA',
      cargoCancelacion: 0,
      motivoCancelacion: null,
      lineas: [],
    });
  }

  /** El componente pide también perfil y bitácora al inicializarse (S4). */
  function responderComplementos(): void {
    http.expectOne('/api/reservas/reserva-1/perfil').flush({
      id: 'huesped-1',
      nombre: 'Ana Torres',
      correo: 'ana@example.com',
      telefono: '123456789',
      documento: '12345678A',
      tipoDocumento: 'DNI',
      notas: 'Prefiere piso alto',
      consentimientoDatos: true,
      fechaConsentimiento: '2026-01-05',
      datosPersonales: false,
      solicitudSupresion: false,
      datosAnonimizados: false,
      estanciasAnteriores: [{
        codigoConfirmacion: 'ANT12345',
        fechaEntrada: '2026-01-10',
        fechaSalida: '2026-01-13',
        estado: 'FINALIZADA',
        numeroHabitacion: '101',
        total: 348,
      }],
    });
    http.expectOne((peticion) => peticion.url === '/api/bitacora'
      && peticion.params.get('entidad') === 'reserva'
      && peticion.params.get('entidadId') === 'reserva-1').flush([{
      id: 'bitacora-1',
      entidad: 'reserva',
      entidadId: 'reserva-1',
      campo: 'estado',
      valorAnterior: 'PENDIENTE',
      valorNuevo: 'CONFIRMADA',
      accion: 'CONFIRMAR',
      fecha: '2026-11-20T15:00:00Z',
      usuario: 'gerente',
    }]);
  }

  function permisos(...permisos: string[]): void {
    TestBed.inject(AuthService).sesion.set({
      token: 'token',
      tipo: 'RECEPCIONISTA',
      nombreUsuario: 'recepcion',
      id: 'usuario-1',
      permisos,
    });
  }

  it('muestra el detalle y permite cancelar', async () => {
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();
    responderComplementos();

    http.expectOne('/api/reservas/reserva-1').flush({
      id: 'reserva-1',
      codigoConfirmacion: 'ABC12345',
      fechaEntrada: '2026-11-20',
      fechaSalida: '2026-11-23',
      estado: 'CONFIRMADA',
      titular: 'Ana Torres',
      adultos: 2,
      ninos: 0,
      descuentoPorcentaje: 0,
      total: 348,
      tipoGarantia: 'TARJETA',
      horaLimiteLlegada: null,
      politicaCancelacion: 'MODERADA',
      cargoCancelacion: 0,
      motivoCancelacion: null,
      lineas: [],
    });

    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('ABC12345');

    const promptOriginal = window.prompt;
    window.prompt = () => 'Cambio de planes';
    fixture.componentInstance.cancelar();
    window.prompt = promptOriginal;

    http.expectOne('/api/reservas/reserva-1/cancelar').flush({
      id: 'reserva-1', estado: 'CANCELADA', cargo: 116,
    });
    http.expectOne('/api/reservas/reserva-1').flush({
      id: 'reserva-1',
      codigoConfirmacion: 'ABC12345',
      fechaEntrada: '2026-11-20',
      fechaSalida: '2026-11-23',
      estado: 'CANCELADA',
      titular: 'Ana Torres',
      adultos: 2,
      ninos: 0,
      descuentoPorcentaje: 0,
      total: 348,
      tipoGarantia: 'TARJETA',
      horaLimiteLlegada: null,
      politicaCancelacion: 'MODERADA',
      cargoCancelacion: 116,
      motivoCancelacion: 'Cambio de planes',
      lineas: [],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('116.00');
  });

  it('muestra confirmar solo para estado pendiente y permiso, y bloquea el doble envío', () => {
    permisos('RESERVA_CONFIRMAR');
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();
    responderComplementos();
    responderReserva('PENDIENTE');
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Confirmar reserva');
    fixture.componentInstance.confirmar();
    fixture.componentInstance.confirmar();
    const peticion = http.expectOne('/api/reservas/reserva-1/confirmar');
    expect(peticion.request.body).toEqual({});
    expect(fixture.componentInstance.enviando()).toBe(true);
    peticion.flush({});
    responderReserva('CONFIRMADA');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).not.toContain('Confirmar reserva');
  });

  it('envía motivos recortados en check-in y bloquea el doble envío', () => {
    permisos('CHECKIN_REALIZAR');
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();
    responderComplementos();
    responderReserva('CONFIRMADA');
    fixture.componentInstance.motivoLlegadaAnticipada.set('  Vuelo adelantado  ');
    fixture.componentInstance.motivoEstadoHabitacion.set('   ');
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Registrar check-in');

    fixture.componentInstance.checkIn();
    fixture.componentInstance.checkIn();
    const peticion = http.expectOne('/api/reservas/reserva-1/check-in');
    expect(peticion.request.body).toEqual({
      motivoLlegadaAnticipada: 'Vuelo adelantado',
      motivoEstadoHabitacion: null,
    });
    peticion.flush({}, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent)
      .toContain('La operación entra en conflicto con el estado actual.');
  });

  it('oculta confirmación y check-in sin permisos aunque el estado sea aplicable', () => {
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();
    responderComplementos();
    responderReserva('CONFIRMADA');
    fixture.detectChanges();
    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).not.toContain('Registrar check-in');
    expect(texto).not.toContain('Confirmar reserva');
  });

  it('muestra el mensaje 403 devuelto al confirmar', () => {
    permisos('RESERVA_CONFIRMAR');
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();
    responderComplementos();
    responderReserva('PENDIENTE');
    fixture.componentInstance.confirmar();
    http.expectOne('/api/reservas/reserva-1/confirmar')
      .flush(null, { status: 403, statusText: 'Forbidden' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent)
      .toContain('No tienes permiso para realizar esta acción.');
  });

  it('muestra el perfil del huésped y la bitácora de la reserva', () => {
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();
    responderComplementos();
    responderReserva('CONFIRMADA');
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('Perfil del huésped');
    expect(texto).toContain('Prefiere piso alto');
    expect(texto).toContain('ANT12345');
    expect(texto).toContain('Bitácora de la reserva');
    expect(texto).toContain('CONFIRMAR');
    expect(texto).toContain('gerente');
  });
});
