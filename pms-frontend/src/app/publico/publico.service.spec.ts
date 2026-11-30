import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { PublicoService } from './publico.service';

describe('PublicoService S5.3', () => {
  let servicio: PublicoService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(PublicoService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  const busqueda = {
    fechaEntrada: '2027-01-10',
    fechaSalida: '2027-01-12',
    adultos: 2,
    ninos: 0,
  };

  it('consulta disponibilidad con query params y sin credencial administrativa', () => {
    servicio.disponibilidad({ ...busqueda, tipoCodigo: 'SUITE' }).subscribe();

    const peticion = http.expectOne((solicitud) => solicitud.url === '/api/publico/disponibilidad');
    expect(peticion.request.method).toBe('GET');
    expect(peticion.request.params.get('fechaEntrada')).toBe('2027-01-10');
    expect(peticion.request.params.get('fechaSalida')).toBe('2027-01-12');
    expect(peticion.request.params.get('adultos')).toBe('2');
    expect(peticion.request.params.get('ninos')).toBe('0');
    expect(peticion.request.params.get('tipo')).toBe('SUITE');
    expect(peticion.request.headers.has('Authorization')).toBe(false);
    peticion.flush({ fechaEntrada: '2027-01-10', fechaSalida: '2027-01-12', noches: 2, opciones: [] });
  });

  it('crea la sesión con el cuerpo de búsqueda', () => {
    servicio.crearSesion({ ...busqueda, tipoCodigo: 'DOBLE' }).subscribe();

    const peticion = http.expectOne('/api/publico/sesiones');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body).toEqual({ ...busqueda, tipoCodigo: 'DOBLE' });
    peticion.flush({
      token: 'sesion-publica',
      esquemaAutorizacion: 'Publico',
      retencion: retencion(),
    });
  });

  it('confirma y libera la retención solo con Authorization e Idempotency-Key', () => {
    servicio.confirmarRetencion('token-1', 'clave-1').subscribe();
    let peticion = http.expectOne('/api/publico/retenciones');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body).toBeNull();
    expect(peticion.request.headers.get('Authorization')).toBe('Publico token-1');
    expect(peticion.request.headers.get('Idempotency-Key')).toBe('clave-1');
    peticion.flush(retencion());

    servicio.liberarRetencion('token-1', 'clave-2').subscribe();
    peticion = http.expectOne('/api/publico/retenciones/actual');
    expect(peticion.request.method).toBe('DELETE');
    expect(peticion.request.headers.get('Idempotency-Key')).toBe('clave-2');
    peticion.flush({ ...retencion(), estado: 'LIBERADA' });
  });

  it('crea la reserva con el payload del huésped y conserva las credenciales de una entrega', () => {
    servicio.crearReserva('token-1', 'clave-reserva', {
      nombre: 'Ana Torres',
      correo: 'ana@example.com',
      telefono: null,
      adultos: 2,
      ninos: 0,
      aceptaTratamientoDatos: true,
      aceptaComunicaciones: true,
    }).subscribe();

    const peticion = http.expectOne('/api/publico/reservas');
    expect(peticion.request.headers.get('Authorization')).toBe('Publico token-1');
    expect(peticion.request.headers.get('Idempotency-Key')).toBe('clave-reserva');
    expect(peticion.request.body.telefono).toBeNull();
    expect(peticion.request.body.aceptaTratamientoDatos).toBe(true);
    expect(peticion.request.body.aceptaComunicaciones).toBe(true);
    peticion.flush({
      estado: 'PENDIENTE',
      total: 348,
      moneda: 'USD',
      credencialPago: 'pago-token',
      credencialConsulta: 'consulta-token',
    });
  });

  it('inicia checkout sin cuerpo y consulta el estado con la credencial de consulta', () => {
    servicio.crearCheckout('pago-token', 'clave-pago').subscribe();
    const checkout = http.expectOne('/api/publico/pagos/checkout');
    expect(checkout.request.method).toBe('POST');
    expect(checkout.request.body).toBeNull();
    expect(checkout.request.headers.get('Authorization')).toBe('Publico pago-token');
    expect(checkout.request.headers.get('Idempotency-Key')).toBe('clave-pago');
    checkout.flush({ estado: 'PENDIENTE', urlCheckout: 'https://checkout.test', importe: 348, moneda: 'USD' });

    servicio.estadoReserva('consulta-token').subscribe();
    const estado = http.expectOne('/api/publico/reservas/estado');
    expect(estado.request.headers.get('Authorization')).toBe('Publico consulta-token');
    estado.flush({ estado: 'PENDIENTE', codigoConfirmacion: null, estadoComunicacion: 'PENDIENTE' });
  });

  it('consulta y completa el pre-registro con idempotencia', () => {
    servicio.consultarPreRegistro('pre-token').subscribe();
    let peticion = http.expectOne('/api/publico/pre-registros');
    expect(peticion.request.headers.get('Authorization')).toBe('Publico pre-token');
    peticion.flush({ estado: 'BORRADOR', llegadaEstimada: null, aceptaCondiciones: false, versionTerminos: null });

    servicio.completarPreRegistro('pre-token', 'clave-pre', {
      llegadaEstimada: '18:30',
      aceptaCondiciones: true,
      versionTerminos: 'v1',
    }).subscribe();
    peticion = http.expectOne('/api/publico/pre-registros');
    expect(peticion.request.method).toBe('PUT');
    expect(peticion.request.body).toEqual({
      llegadaEstimada: '18:30',
      aceptaCondiciones: true,
      versionTerminos: 'v1',
    });
    expect(peticion.request.headers.get('Idempotency-Key')).toBe('clave-pre');
    peticion.flush({ estado: 'COMPLETADO', llegadaEstimada: '18:30', aceptaCondiciones: true, versionTerminos: 'v1' });
  });

  function retencion() {
    return {
      estado: 'ACTIVA',
      segundosRestantes: 600,
      fechaEntrada: '2027-01-10',
      fechaSalida: '2027-01-12',
      tipoCodigo: 'DOBLE',
    };
  }
});
