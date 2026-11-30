import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { BitacoraEntry } from '../bitacora.service';
import { BitacoraComponent } from './bitacora.component';

const ENTRADAS: BitacoraEntry[] = [
  {
    id: 'entrada-1',
    entidad: 'reserva',
    entidadId: 'reserva-1',
    campo: 'estado',
    valorAnterior: 'PENDIENTE',
    valorNuevo: 'CONFIRMADA',
    accion: 'CAMBIO_ESTADO',
    fecha: '2026-11-20T10:05:00',
    usuario: 'recepcion',
  },
  {
    id: 'entrada-2',
    entidad: 'reserva',
    entidadId: 'reserva-1',
    campo: null,
    valorAnterior: null,
    valorNuevo: null,
    accion: 'CHECKIN',
    fecha: '2026-11-21T08:00:00',
    usuario: 'auditor',
  },
];

function textoDe(fixture: ComponentFixture<BitacoraComponent>): string {
  return (fixture.nativeElement as HTMLElement).textContent ?? '';
}

describe('BitacoraComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [BitacoraComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('muestra las entradas con fecha legible, usuario, acción y valores', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?limite=50').flush(ENTRADAS);
    await fixture.whenStable();
    fixture.detectChanges();

    const texto = textoDe(fixture);
    expect(texto).toContain('20/11/2026 10:05');
    expect(texto).toContain('recepcion');
    expect(texto).toContain('CAMBIO_ESTADO');
    expect(texto).toContain('reserva · reserva-1');
    expect(texto).toContain('PENDIENTE');
    expect(texto).toContain('CONFIRMADA');
    expect(texto).toContain('—');
    expect((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr').length).toBe(2);
  });

  it('aplica los filtros de entidad, fechas y límite', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?limite=50').flush(ENTRADAS);

    fixture.componentInstance.entidad.set('reserva');
    fixture.componentInstance.desde.set('2026-11-01');
    fixture.componentInstance.hasta.set('2026-11-30');
    fixture.componentInstance.limite.set(10);
    fixture.componentInstance.consultar();

    const peticion = http.expectOne(
      '/api/bitacora?entidad=reserva&desde=2026-11-01&hasta=2026-11-30&limite=10',
    );
    expect(peticion.request.method).toBe('GET');
    peticion.flush([ENTRADAS[0]]);
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr').length).toBe(1);
    expect(textoDe(fixture)).toContain('CAMBIO_ESTADO');
  });

  it('muestra el estado vacío cuando no hay entradas', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?limite=50').flush([]);
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain(
      'No hay entradas en la bitácora para los filtros seleccionados.',
    );
  });

  it('muestra un aviso de error si falla la consulta', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?limite=50').flush('fallo', {
      status: 500,
      statusText: 'Server Error',
    });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('No se pudo cargar la bitácora.');
  });
});
