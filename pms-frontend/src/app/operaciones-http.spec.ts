import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { EstanciaService } from './estancia.service';
import { FolioService } from './folio.service';
import { LimpiezaService } from './limpieza.service';
import { ReservaService } from './reserva.service';

describe('contratos HTTP de operación', () => {
  let http: HttpTestingController;
  let reservas: ReservaService;
  let estancias: EstanciaService;
  let folios: FolioService;
  let limpieza: LimpiezaService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    reservas = TestBed.inject(ReservaService);
    estancias = TestBed.inject(EstanciaService);
    folios = TestBed.inject(FolioService);
    limpieza = TestBed.inject(LimpiezaService);
  });

  afterEach(() => http.verify());

  it('confirma y hace check-in con URL relativa y los motivos reales', () => {
    reservas.confirmar('res-14').subscribe();
    const confirmar = http.expectOne('/api/reservas/res-14/confirmar');
    expect(confirmar.request.method).toBe('POST');
    expect(confirmar.request.body).toEqual({});
    confirmar.flush({});

    const solicitud = {
      motivoLlegadaAnticipada: 'Vuelo adelantado',
      motivoEstadoHabitacion: null,
    };
    reservas.checkIn('res-14', solicitud).subscribe();
    const checkIn = http.expectOne('/api/reservas/res-14/check-in');
    expect(checkIn.request.method).toBe('POST');
    expect(checkIn.request.body).toEqual(solicitud);
    checkIn.flush({});
  });

  it('consulta estancias, folio y comprobante por sus rutas relativas', () => {
    estancias.listar().subscribe();
    estancias.obtener('est-15').subscribe();
    folios.obtenerPorEstancia('est-15').subscribe();
    folios.comprobante('fol-15').subscribe();

    for (const url of [
      '/api/estancias',
      '/api/estancias/est-15',
      '/api/estancias/est-15/folio',
      '/api/folios/fol-15/comprobante',
    ]) {
      const peticion = http.expectOne(url);
      expect(peticion.request.method).toBe('GET');
      peticion.flush(url === '/api/estancias' ? [] : {});
    }
  });

  it('envía cargo y pago tipados sin transformar sus bodies', () => {
    const cargo = { operacionId: 'op-cargo', concepto: 'Minibar', monto: 12.5 };
    const pago = {
      operacionId: 'op-pago',
      metodo: 'TRANSFERENCIA' as const,
      monto: 20,
      referencia: 'REF-8',
    };
    folios.cargo('fol-16', cargo).subscribe();
    folios.pago('fol-16', pago).subscribe();

    const cargoHttp = http.expectOne('/api/folios/fol-16/cargos');
    expect(cargoHttp.request.method).toBe('POST');
    expect(cargoHttp.request.body).toEqual(cargo);
    cargoHttp.flush({});

    const pagoHttp = http.expectOne('/api/folios/fol-16/pagos');
    expect(pagoHttp.request.method).toBe('POST');
    expect(pagoHttp.request.body).toEqual(pago);
    pagoHttp.flush({});
  });

  it('hace PATCH del estado de limpieza con el body contractual', () => {
    limpieza.cambiarEstado('hab-17', 'LIMPIA').subscribe();
    const peticion = http.expectOne('/api/habitaciones/hab-17/estado-limpieza');
    expect(peticion.request.method).toBe('PATCH');
    expect(peticion.request.body).toEqual({ estado: 'LIMPIA' });
    peticion.flush({});
  });

  it('propaga los errores HTTP para que la interfaz aplique el contrato de error', () => {
    let recibido: unknown;
    reservas.confirmar('res-error').subscribe({ error: (error) => recibido = error });
    http.expectOne('/api/reservas/res-error/confirmar')
      .flush({ mensaje: 'Conflicto' }, { status: 409, statusText: 'Conflict' });
    expect(recibido).toBeInstanceOf(HttpErrorResponse);
  });
});
