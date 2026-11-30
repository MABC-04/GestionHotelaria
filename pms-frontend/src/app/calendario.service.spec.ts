import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { CalendarioService } from './calendario.service';

describe('CalendarioService D0.2', () => {
  let servicio: CalendarioService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    servicio = TestBed.inject(CalendarioService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('envía rango 7/14/30 y solo los filtros presentes', () => {
    for (const dias of [7, 14, 30] as const) {
      servicio.consultar({
        desde: '2026-11-20',
        dias,
        tipo: 'SUITE',
        piso: 2,
        habitacion: '202',
        estado: 'EN_CASA',
      }).subscribe();

      const peticion = http.expectOne((solicitud) =>
        solicitud.url === '/api/calendario' && solicitud.params.get('dias') === String(dias),
      );
      expect(peticion.request.method).toBe('GET');
      expect(peticion.request.params.get('desde')).toBe('2026-11-20');
      expect(peticion.request.params.get('tipo')).toBe('SUITE');
      expect(peticion.request.params.get('piso')).toBe('2');
      expect(peticion.request.params.get('habitacion')).toBe('202');
      expect(peticion.request.params.get('estado')).toBe('EN_CASA');
      peticion.flush(calendario(dias));
    }

    servicio.consultar({ dias: 7 }).subscribe();
    const sinFiltros = http.expectOne((solicitud) =>
      solicitud.url === '/api/calendario' && solicitud.params.get('dias') === '7',
    );
    expect(sinFiltros.request.params.has('desde')).toBe(false);
    expect(sinFiltros.request.params.has('tipo')).toBe(false);
    expect(sinFiltros.request.params.has('piso')).toBe(false);
    expect(sinFiltros.request.params.has('habitacion')).toBe(false);
    expect(sinFiltros.request.params.has('estado')).toBe(false);
    sinFiltros.flush(calendario(7));
  });

  function calendario(dias: number) {
    return {
      desde: '2026-11-20',
      hasta: `2026-12-${String(dias).padStart(2, '0')}`,
      fechaOperativa: '2026-11-20',
      zonaHoraria: 'America/Guayaquil',
      habitaciones: [],
    };
  }
});
