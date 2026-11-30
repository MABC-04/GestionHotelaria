import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { TarifaService } from './tarifa.service';

describe('TarifaService D0.2', () => {
  let servicio: TarifaService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(TarifaService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('usa los contratos HTTP de lista, detalle, alta, modificación y estado', () => {
    servicio.listar().subscribe();
    http.expectOne('/api/tarifas').flush([]);

    servicio.obtener('tar-1').subscribe();
    http.expectOne('/api/tarifas/tar-1').flush(tarifa());

    servicio.crear(solicitud()).subscribe();
    let peticion = http.expectOne('/api/tarifas');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body.montoPorNoche).toBe(125.5);
    peticion.flush(tarifa());

    servicio.actualizar('tar-1', solicitud()).subscribe();
    peticion = http.expectOne('/api/tarifas/tar-1');
    expect(peticion.request.method).toBe('PATCH');
    peticion.flush(tarifa());

    servicio.cambiarEstado('tar-1', false).subscribe();
    peticion = http.expectOne('/api/tarifas/tar-1/estado');
    expect(peticion.request.method).toBe('PATCH');
    expect(peticion.request.body).toEqual({ activa: false });
    peticion.flush({ ...tarifa(), activa: false });
  });

  function solicitud() {
    return {
      codigo: 'PRUEBA',
      nombre: 'Tarifa prueba',
      tipoCodigo: 'DOBLE',
      politicaCodigo: 'MODERADA',
      plan: 'DESAYUNO',
      vigenciaInicio: '2027-01-01',
      vigenciaFin: '2027-01-31',
      estanciaMinima: 1,
      estanciaMaxima: 0,
      cierreLlegadaDias: 0,
      cierreSalidaDias: 0,
      montoPorNoche: 125.5,
      impuestoPorcentaje: 16,
    };
  }

  function tarifa() {
    return {
      id: 'tar-1',
      ...solicitud(),
      horasLimite: 48,
      cargoNoches: 1,
      cargoPorcentaje: 0,
      reembolsable: true,
      activa: true,
    };
  }
});
