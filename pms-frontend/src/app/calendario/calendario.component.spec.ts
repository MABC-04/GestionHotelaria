import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { CalendarioComponent } from './calendario.component';

describe('CalendarioComponent D0.2', () => {
  let fixture: ComponentFixture<CalendarioComponent>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CalendarioComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CalendarioComponent);
    fixture.detectChanges();
    const inicial = http.expectOne((peticion) => peticion.url === '/api/calendario');
    expect(inicial.request.params.has('desde')).toBe(false);
    inicial.flush(respuesta());
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  it('navega periodos 7/14/30 y aplica tipo, habitación y estado', () => {
    fixture.componentInstance.cambiarDias('14');
    let peticion = http.expectOne((solicitud) =>
      solicitud.params.get('desde') === '2026-11-20' && solicitud.params.get('dias') === '14',
    );
    peticion.flush({ ...respuesta(), hasta: '2026-12-04' });

    fixture.componentInstance.tipo.set('SUITE');
    fixture.componentInstance.cambiarPiso('2');
    fixture.componentInstance.habitacion.set(' 202 ');
    fixture.componentInstance.estado.set('CONFIRMADA');
    fixture.componentInstance.consultar();
    peticion = http.expectOne((solicitud) =>
      solicitud.params.get('tipo') === 'SUITE'
      && solicitud.params.get('piso') === '2'
      && solicitud.params.get('habitacion') === '202'
      && solicitud.params.get('estado') === 'CONFIRMADA',
    );
    peticion.flush(respuesta());

    fixture.componentInstance.cambiarDias('30');
    http.expectOne((solicitud) => solicitud.params.get('dias') === '30')
      .flush({ ...respuesta(), hasta: '2026-12-20' });
    fixture.componentInstance.mover(1);
    http.expectOne((solicitud) => solicitud.params.get('desde') === '2026-12-20')
      .flush({ ...respuesta(), desde: '2026-12-20', hasta: '2027-01-19' });

    fixture.componentInstance.irHoy();
    http.expectOne((solicitud) => solicitud.params.get('desde') === '2026-11-19')
      .flush({ ...respuesta(), desde: '2026-11-19', hasta: '2026-12-19' });
  });

  it('recorta intervalos al rango [desde,hasta) y omite los que solo tocan el borde', () => {
    expect(fixture.componentInstance.tramo('2026-11-18', '2026-11-22'))
      .toEqual({ columna: '2 / span 2', noches: 2 });
    expect(fixture.componentInstance.tramo('2026-11-25', '2026-12-01'))
      .toEqual({ columna: '7 / span 2', noches: 2 });
    expect(fixture.componentInstance.tramo('2026-11-18', '2026-11-20')).toBeNull();
    expect(fixture.componentInstance.tramo('2026-11-27', '2026-11-29')).toBeNull();
  });

  it('enlaza cada ocupación con su reserva y no convierte retenciones en enlaces', () => {
    const elemento = fixture.nativeElement as HTMLElement;
    const reserva = elemento.querySelector<HTMLAnchorElement>('a.barra.ocupacion');
    expect(reserva?.getAttribute('href')).toBe('/reservas/res-1');
    expect(reserva?.getAttribute('aria-label')).toContain('2 noches');
    expect(elemento.querySelectorAll('.barra--retencion')).toHaveLength(1);
    expect(elemento.querySelectorAll('a.barra--retencion')).toHaveLength(0);
  });

  function respuesta() {
    return {
      desde: '2026-11-20',
      hasta: '2026-11-27',
      fechaOperativa: '2026-11-19',
      zonaHoraria: 'America/Guayaquil',
      habitaciones: [{
        id: 'hab-101',
        numero: '101',
        piso: 1,
        tipo: 'DOBLE',
        ocupaciones: [{
          reservaId: 'res-1',
          codigoConfirmacion: 'ABC12345',
          estado: 'CONFIRMADA',
          entrada: '2026-11-20',
          salida: '2026-11-22',
        }],
        retenciones: [{
          id: 'ret-1',
          entrada: '2026-11-23',
          salida: '2026-11-24',
          expiraEn: '2026-11-29T10:10:00Z',
        }],
      }],
    };
  }
});
