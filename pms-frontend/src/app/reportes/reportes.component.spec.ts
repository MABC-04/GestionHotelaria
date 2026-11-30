import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Indicadores } from '../reportes.service';
import { ReportesComponent } from './reportes.component';

const INDICADORES: Indicadores = {
  desde: '2026-11-01',
  hasta: '2026-11-30',
  moneda: 'USD',
  habitacionesDisponibles: 120,
  nochesVendidas: 90,
  ocupacionPorcentaje: 75,
  ingresos: 13500,
  adr: 150,
  revpar: 112.5,
  cancelaciones: 3,
  porCanal: [
    { canal: 'DIRECTO', reservas: 8, ingresos: 9600 },
    { canal: 'OTA', reservas: 4, ingresos: 3900 },
  ],
};

function textoDe(fixture: ComponentFixture<ReportesComponent>): string {
  return (fixture.nativeElement as HTMLElement).textContent ?? '';
}

describe('ReportesComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReportesComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('muestra los indicadores y el total de reservas por canal', async () => {
    const fixture = TestBed.createComponent(ReportesComponent);
    fixture.detectChanges();
    http.expectOne('/api/reportes/indicadores').flush(INDICADORES);
    await fixture.whenStable();
    fixture.detectChanges();

    const texto = textoDe(fixture);
    expect(texto).toContain('75.00 %');
    expect(texto).toContain('150.00 USD');
    expect(texto).toContain('112.50 USD');
    expect(texto).toContain('13500.00 USD');
    expect(texto).toContain('90');
    expect(texto).toContain('Cancelaciones3');
    expect(texto).toContain('DIRECTO');
    expect(texto).toContain('OTA');

    const pie = (fixture.nativeElement as HTMLElement).querySelector('tfoot')?.textContent ?? '';
    expect(pie).toContain('12');
    expect(pie).toContain('13500.00 USD');
  });

  it('recarga el informe con las fechas opcionales', async () => {
    const fixture = TestBed.createComponent(ReportesComponent);
    fixture.detectChanges();
    http.expectOne('/api/reportes/indicadores').flush(INDICADORES);

    fixture.componentInstance.desde.set('2026-11-01');
    fixture.componentInstance.hasta.set('2026-11-30');
    fixture.componentInstance.consultar();

    const peticion = http.expectOne('/api/reportes/indicadores?desde=2026-11-01&hasta=2026-11-30');
    expect(peticion.request.method).toBe('GET');
    peticion.flush({ ...INDICADORES, ocupacionPorcentaje: 82.5, cancelaciones: 5 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('82.50 %');
    expect(textoDe(fixture)).not.toContain('75.00 %');
  });

  it('avisa del rango inválido sin consultar el backend', async () => {
    const fixture = TestBed.createComponent(ReportesComponent);
    fixture.detectChanges();
    http.expectOne('/api/reportes/indicadores').flush(INDICADORES);

    fixture.componentInstance.desde.set('2026-12-01');
    fixture.componentInstance.hasta.set('2026-11-01');
    fixture.componentInstance.consultar();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('El rango de fechas es inválido');
    expect(textoDe(fixture)).not.toContain('82.50 %');
  });

  it('muestra un aviso de error si falla la consulta', async () => {
    const fixture = TestBed.createComponent(ReportesComponent);
    fixture.detectChanges();
    http.expectOne('/api/reportes/indicadores').flush('fallo', {
      status: 500,
      statusText: 'Server Error',
    });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('No se pudieron cargar los indicadores del periodo.');
  });
});
