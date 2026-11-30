import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ReservaPublicaComponent } from './reserva-publica.component';

describe('ReservaPublicaComponent S5.3', () => {
  let fixture: ComponentFixture<ReservaPublicaComponent>;
  let http: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [ReservaPublicaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ReservaPublicaComponent);
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture.destroy();
    http.verify();
    sessionStorage.clear();
  });

  it('busca, retiene y crea la reserva con credenciales aisladas', () => {
    const componente = fixture.componentInstance;
    componente.buscar();

    const busqueda = http.expectOne((peticion) => peticion.url === '/api/publico/disponibilidad');
    expect(busqueda.request.params.get('adultos')).toBe('2');
    busqueda.flush(disponibilidad());
    fixture.detectChanges();
    expect(texto()).toContain('Doble estándar');

    componente.elegir(componente.disponibilidad()!.opciones[0]);
    const sesion = http.expectOne('/api/publico/sesiones');
    expect(sesion.request.body.tipoCodigo).toBe('DOBLE');
    sesion.flush({
      token: 'sesion-token',
      esquemaAutorizacion: 'Publico',
      retencion: retencion('ACTIVA'),
    });
    fixture.detectChanges();
    expect(componente.paso()).toBe('datos');
    expect(texto()).toContain('Habitación retenida');

    componente.huesped.setValue({
      nombre: 'Ana Torres',
      correo: 'ana@example.com',
      telefono: '  ',
      aceptaTratamientoDatos: true,
      aceptaComunicaciones: false,
    });
    componente.crearReserva();
    componente.crearReserva();

    const reserva = http.expectOne('/api/publico/reservas');
    expect(reserva.request.method).toBe('POST');
    expect(reserva.request.headers.get('Authorization')).toBe('Publico sesion-token');
    expect(reserva.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(reserva.request.body).toEqual({
      nombre: 'Ana Torres',
      correo: 'ana@example.com',
      telefono: null,
      adultos: 2,
      ninos: 0,
      aceptaTratamientoDatos: true,
      aceptaComunicaciones: false,
    });
    reserva.flush({
      estado: 'PENDIENTE',
      total: 348,
      moneda: 'USD',
      credencialPago: 'pago-token',
      credencialConsulta: 'consulta-token',
    });
    fixture.detectChanges();

    expect(componente.paso()).toBe('pago');
    expect(sessionStorage.getItem('pms.publico.credenciales'))
      .toContain('consulta-token');
    expect(texto()).toContain('Pago seguro');
    http.expectOne('/api/publico/reservas/estado').flush({
      estado: 'PENDIENTE',
      codigoConfirmacion: null,
      estadoComunicacion: 'PENDIENTE',
    });
    fixture.detectChanges();
    expect(texto()).toContain('Pago pendiente de verificación');

    componente.consultarEstado();
    http.expectOne('/api/publico/reservas/estado').flush({
      estado: 'CONFIRMADA',
      codigoConfirmacion: 'ABC12345',
      estadoComunicacion: 'ENVIADA',
    });
    fixture.detectChanges();

    expect(texto()).toContain('Pago verificado y reserva confirmada');
    expect(texto()).not.toContain('Ir a pagar');
    const guardadas = sessionStorage.getItem('pms.publico.credenciales') ?? '';
    expect(guardadas).not.toContain('pago-token');
    expect(guardadas).toContain('consulta-token');
  });

  it('vuelve a la búsqueda cuando el servidor informa retención expirada', () => {
    const componente = fixture.componentInstance;
    componente.buscar();
    http.expectOne((peticion) => peticion.url === '/api/publico/disponibilidad').flush(disponibilidad());

    componente.elegir(componente.disponibilidad()!.opciones[0]);
    http.expectOne('/api/publico/sesiones').flush({
      token: 'sesion-token',
      esquemaAutorizacion: 'Publico',
      retencion: retencion('EXPIRADA'),
    });

    expect(componente.paso()).toBe('busqueda');
    expect(componente.error()).toContain('retención ya no está activa');
  });

  it('no envía la reserva si el formulario es inválido y explica el error', () => {
    const componente = fixture.componentInstance;
    componente.huesped.patchValue({
      nombre: 'Ana', correo: 'correo-invalido', aceptaTratamientoDatos: false,
    });
    componente.crearReserva();

    expect(componente.error()).toContain('Revisa los datos');
    http.expectNone('/api/publico/reservas');
  });

  it('valida el rango de fechas antes de consultar', () => {
    const componente = fixture.componentInstance;
    componente.busqueda.patchValue({ fechaEntrada: '2027-01-10', fechaSalida: '2027-01-10' });
    componente.buscar();

    expect(componente.error()).toContain('salida debe ser posterior');
    http.expectNone('/api/publico/disponibilidad');
  });

  function texto(): string {
    return (fixture.nativeElement as HTMLElement).textContent ?? '';
  }

  function retencion(estado: string) {
    return {
      estado,
      segundosRestantes: estado === 'ACTIVA' ? 600 : 0,
      fechaEntrada: '2027-01-10',
      fechaSalida: '2027-01-12',
      tipoCodigo: 'DOBLE',
    };
  }

  function disponibilidad() {
    return {
      fechaEntrada: '2027-01-10',
      fechaSalida: '2027-01-12',
      noches: 2,
      opciones: [{
        tipoCodigo: 'DOBLE',
        tipoNombre: 'Doble estándar',
        tarifaCodigo: 'FLEX',
        politicaCodigo: 'FLEXIBLE',
        estanciaMinima: 1,
        estanciaMaxima: 0,
        cierreLlegadaDias: 0,
        cierreSalidaDias: 0,
        disponibles: 3,
        subtotal: 300,
        impuestos: 48,
        total: 348,
        moneda: 'USD',
      }],
    };
  }
});
