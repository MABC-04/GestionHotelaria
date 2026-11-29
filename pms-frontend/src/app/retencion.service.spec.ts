import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { RetencionService } from './retencion.service';

describe('RetencionService', () => {
  let servicio: RetencionService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(RetencionService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('crea la retención con el contrato HTTP completo', () => {
    const solicitud = {
      operacionId: 'op-1',
      habitacionId: 'hab-101',
      fechaEntrada: '2027-01-10',
      fechaSalida: '2027-01-12',
    };
    servicio.crear(solicitud).subscribe();

    const peticion = http.expectOne('/api/retenciones');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body).toEqual(solicitud);
    peticion.flush({});
  });

  it('consulta y libera una retención concreta', () => {
    servicio.obtener('ret-1').subscribe();
    const consulta = http.expectOne('/api/retenciones/ret-1');
    expect(consulta.request.method).toBe('GET');
    consulta.flush({});

    servicio.liberar('ret-1').subscribe();
    const liberacion = http.expectOne('/api/retenciones/ret-1/liberar');
    expect(liberacion.request.method).toBe('POST');
    expect(liberacion.request.body).toEqual({});
    liberacion.flush({});
  });
});
