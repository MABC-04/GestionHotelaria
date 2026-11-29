import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';

import { ReservaNuevaComponent } from './reserva-nueva.component';

describe('ReservaNuevaComponent D0.1', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReservaNuevaComponent>;
  let navegar: ReturnType<typeof vi.fn>;

  beforeEach(async () => {
    vi.useFakeTimers();
    navegar = vi.fn(() => Promise.resolve(true));
    await TestBed.configureTestingModule({
      imports: [ReservaNuevaComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Router, useValue: { navigate: navegar } },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              queryParamMap: convertToParamMap({
                habitacion: 'hab-101',
                numero: '101',
                desde: '2026-11-20',
                hasta: '2026-11-23',
              }),
            },
          },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    if (fixture && !fixture.componentRef.hostView.destroyed) {
      fixture.destroy();
      const liberaciones = http.match((peticion) => peticion.url.endsWith('/liberar'));
      liberaciones.forEach((peticion) => peticion.flush(retencion('LIBERADA', 0)));
    }
    http.verify();
    vi.useRealTimers();
  });

  it('retiene automáticamente y envía retencionId sin permitir doble submit', () => {
    iniciarActiva();

    fixture.componentInstance.crear();
    fixture.componentInstance.crear();

    const reserva = http.expectOne('/api/reservas');
    expect(reserva.request.method).toBe('POST');
    expect(reserva.request.body.retencionId).toBe('ret-1');
    expect(reserva.request.body.habitacionId).toBe('hab-101');
    expect(reserva.request.body.tipoGarantia).toBe('TARJETA');
    http.expectNone('/api/reservas');
    reserva.flush({ id: 'res-1', codigoConfirmacion: 'ABC12345' });
    expect(navegar).toHaveBeenCalledWith(['/reservas', 'res-1']);
  });

  it('reutiliza operacionId tras status 0 y genera otro tras 409', () => {
    crearFixture();
    const primera = http.expectOne('/api/retenciones');
    const operacionInicial = primera.request.body.operacionId;
    primera.error(new ProgressEvent('error'));

    fixture.componentInstance.reintentarRetencion();
    const segundo = http.expectOne('/api/retenciones');
    expect(segundo.request.body.operacionId).toBe(operacionInicial);
    segundo.flush({ codigo: 'CONFLICTO_SOLAPAMIENTO' }, { status: 409, statusText: 'Conflict' });

    fixture.componentInstance.reintentarRetencion();
    const tercero = http.expectOne('/api/retenciones');
    expect(tercero.request.body.operacionId).not.toBe(operacionInicial);
    tercero.flush(retencion('ACTIVA', 600));
  });

  it('usa el countdown del servidor y bloquea al expirar', () => {
    iniciarActiva(2);
    expect(fixture.componentInstance.cuentaRegresiva()).toBe('0:02');

    vi.advanceTimersByTime(2000);

    expect(fixture.componentInstance.segundosRestantes()).toBe(0);
    expect(fixture.componentInstance.puedeCrear()).toBe(false);
    fixture.componentInstance.crear();
    http.expectNone('/api/reservas');
  });

  it('el polling con exhaustMap no solapa y se cancela al destruir', () => {
    iniciarActiva();
    vi.advanceTimersByTime(3000);
    const pendiente = http.expectOne('/api/retenciones/ret-1');

    vi.advanceTimersByTime(6000);
    http.expectNone('/api/retenciones/ret-1');
    pendiente.flush(retencion('ACTIVA', 570));

    fixture.destroy();
    http.expectOne('/api/retenciones/ret-1/liberar').flush(retencion('LIBERADA', 0));
    vi.advanceTimersByTime(9000);
    http.expectNone('/api/retenciones/ret-1');
  });

  it('libera al salir, pero recupera CONSUMIDA navegando a la reserva', () => {
    iniciarActiva();
    vi.advanceTimersByTime(3000);
    http.expectOne('/api/retenciones/ret-1').flush({
      ...retencion('CONSUMIDA', 0),
      reservaId: 'res-recuperada',
    });

    expect(navegar).toHaveBeenCalledWith(['/reservas', 'res-recuperada']);
    fixture.destroy();
    http.expectNone('/api/retenciones/ret-1/liberar');
  });

  it('renovar libera la anterior y usa una operación nueva para el nuevo rango', () => {
    iniciarActiva();
    const operacionAnterior = operacionDePrimeraCreacion;
    fixture.componentInstance.cambiarHasta({
      target: { value: '2026-11-24' },
    } as unknown as Event);
    fixture.componentInstance.actualizarRetencion();

    http.expectOne('/api/retenciones/ret-1/liberar').flush(retencion('LIBERADA', 0));
    const nueva = http.expectOne('/api/retenciones');
    expect(nueva.request.body.operacionId).not.toBe(operacionAnterior);
    expect(nueva.request.body.fechaSalida).toBe('2026-11-24');
    nueva.flush({ ...retencion('ACTIVA', 600), id: 'ret-2', fechaSalida: '2026-11-24' });
  });

  let operacionDePrimeraCreacion = '';

  function crearFixture(): void {
    fixture = TestBed.createComponent(ReservaNuevaComponent);
    fixture.detectChanges();
  }

  function iniciarActiva(segundos = 600): void {
    crearFixture();
    const peticion = http.expectOne('/api/retenciones');
    operacionDePrimeraCreacion = peticion.request.body.operacionId;
    expect(peticion.request.method).toBe('POST');
    peticion.flush(retencion('ACTIVA', segundos));
  }

  function retencion(estado: 'ACTIVA' | 'CONSUMIDA' | 'EXPIRADA' | 'LIBERADA', segundos: number) {
    return {
      id: 'ret-1',
      habitacionId: 'hab-101',
      fechaEntrada: '2026-11-20',
      fechaSalida: '2026-11-23',
      estado,
      creadaEn: '2026-11-29T10:00:00Z',
      expiraEn: '2026-11-29T10:10:00Z',
      reservaId: null,
      segundosRestantes: segundos,
    };
  }
});
