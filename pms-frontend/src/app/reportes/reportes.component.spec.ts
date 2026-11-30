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
    {
      canal: 'DIRECTO',
      reservas: 8,
      ingresos: 9000,
      habitacionesNocheReales: 30,
      habitacionesNocheProyectadas: 30,
      ingresoAlojamientoReal: 4500,
      ingresoAlojamientoProyectado: 4500,
    },
    {
      canal: 'OTA',
      reservas: 4,
      ingresos: 4500,
      habitacionesNocheReales: 10,
      habitacionesNocheProyectadas: 20,
      ingresoAlojamientoReal: 1500,
      ingresoAlojamientoProyectado: 3000,
    },
  ],
  habitacionesNocheDisponibles: 3480,
  habitacionesNocheReales: 40,
  habitacionesNocheProyectadas: 50,
  ingresoAlojamientoReal: 6000,
  ingresoAlojamientoProyectado: 7500,
  ingresosIncluyenImpuestos: false,
  descuentosAplicados: true,
  criterioFueraDeServicio: 'ESTADO_ACTUAL',
  tendencias: [
    {
      fecha: '2026-11-01',
      habitacionesNocheDisponibles: 120,
      habitacionesNocheReales: 3,
      habitacionesNocheProyectadas: 0,
      ingresoAlojamientoReal: 450,
      ingresoAlojamientoProyectado: 0,
    },
    {
      fecha: '2026-11-15',
      habitacionesNocheDisponibles: 120,
      habitacionesNocheReales: 0,
      habitacionesNocheProyectadas: 4,
      ingresoAlojamientoReal: 0,
      ingresoAlojamientoProyectado: 600,
    },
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

  it('muestra indicadores y desglosa reservas e ingresos reales/proyectados por canal', async () => {
    const fixture = TestBed.createComponent(ReportesComponent);
    fixture.detectChanges();
    http.expectOne('/api/reportes/indicadores').flush(INDICADORES);
    await fixture.whenStable();
    fixture.detectChanges();

    const texto = textoDe(fixture);
    expect(texto).toContain('75.00 %');
    expect(texto).toContain('150.00 USD');
    expect(texto).toContain('112.50 USD');
    expect(texto).toContain('Cancelaciones3');
    expect(texto).toContain('DIRECTO');
    expect(texto).toContain('OTA');
    expect(texto).toContain('Ingreso alojamiento real');
    expect(texto).toContain('6000.00 USD');
    expect(texto).toContain('Ingreso alojamiento proyectado');
    expect(texto).toContain('7500.00 USD');
    expect(texto).toContain('Real');
    expect(texto).toContain('Proyectada');
    expect(texto).toContain('2026-11-01');
    expect(texto).toContain('3 hab.-noche · 450.00 USD');
    expect(texto).toContain('0 hab.-noche · 0.00 USD');
    expect(texto).toContain('Rango [2026-11-01, 2026-11-30)');
    expect(texto).toContain('RevPAR = ingreso de alojamiento real y proyectado / habitaciones-noche disponibles');
    expect(texto).toContain('excluyen impuestos');
    expect(texto).toContain('tienen los descuentos aplicados');
    expect(texto).toContain('se excluyen según su estado actual');
    expect(texto).toContain('Los ceros representan ausencia de actividad');

    const pie = (fixture.nativeElement as HTMLElement).querySelector('tfoot')?.textContent ?? '';
    expect(pie).toContain('12');
    expect(pie).toContain('40');
    expect(pie).toContain('6000.00 USD');
    expect(pie).toContain('50');
    expect(pie).toContain('7500.00 USD');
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

  it('considera inválido un rango vacío por ser semiabierto', () => {
    const fixture = TestBed.createComponent(ReportesComponent);
    fixture.detectChanges();
    http.expectOne('/api/reportes/indicadores').flush(INDICADORES);
    fixture.componentInstance.desde.set('2026-11-01');
    fixture.componentInstance.hasta.set('2026-11-01');
    fixture.componentInstance.consultar();
    fixture.detectChanges();
    expect(textoDe(fixture)).toContain('«desde» debe ser anterior a «hasta»');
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
