import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { PreRegistroService } from './pre-registro.service';

describe('PreRegistroService operativo', () => {
  let servicio: PreRegistroService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(PreRegistroService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lista sin filtro y con el estado solicitado', () => {
    servicio.listar().subscribe();
    let peticion = http.expectOne('/api/pre-registros');
    expect(peticion.request.params.has('estado')).toBe(false);
    peticion.flush([]);

    servicio.listar('COMPLETADO').subscribe();
    peticion = http.expectOne((solicitud) => solicitud.url === '/api/pre-registros'
      && solicitud.params.get('estado') === 'COMPLETADO');
    peticion.flush([]);
  });
});
