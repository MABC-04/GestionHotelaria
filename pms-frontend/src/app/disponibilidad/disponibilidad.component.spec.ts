import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { DisponibilidadComponent } from './disponibilidad.component';

describe('DisponibilidadComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [DisponibilidadComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  async function preparar(): Promise<ReturnType<typeof TestBed.createComponent<DisponibilidadComponent>>> {
    const fixture = TestBed.createComponent(DisponibilidadComponent);
    fixture.detectChanges();
    http.expectOne('/api/habitaciones').flush([
      {
        id: '1',
        tipoId: 't1',
        numero: '101',
        piso: 1,
        tipoCodigo: 'DOBLE',
        tipoNombre: 'Habitación doble',
        estadoLimpieza: 'LIMPIA',
        fueraDeServicio: false,
      },
    ]);
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture;
  }

  it('muestra las habitaciones libres con su total a tres noches', async () => {
    const fixture = await preparar();
    fixture.componentInstance.buscar();

    const peticion = http.expectOne(
      (req) => req.url === '/api/disponibilidad'
        && req.params.get('desde') === '2026-11-20'
        && req.params.get('hasta') === '2026-11-23',
    );
    expect(peticion.request.params.has('tipo')).toBe(false);
    peticion.flush({
      desde: '2026-11-20',
      hasta: '2026-11-23',
      noches: 3,
      moneda: 'USD',
      habitaciones: [
        {
          habitacionId: '1',
          numero: '101',
          tipoCodigo: 'DOBLE',
          tipoNombre: 'Habitación doble',
          tarifaCodigo: 'TAR-DOBLE-2026',
          noches: 3,
          preciosPorNoche: [
            { fecha: '2026-11-20', monto: 100, impuestoPorcentaje: 16, impuesto: 16 },
            { fecha: '2026-11-21', monto: 100, impuestoPorcentaje: 16, impuesto: 16 },
            { fecha: '2026-11-22', monto: 100, impuestoPorcentaje: 16, impuesto: 16 },
          ],
          subtotal: 300,
          impuestos: 48,
          total: 348,
          sinPrecio: false,
          nochesSinPrecio: [],
          estanciaValida: true,
          estanciaMinima: 1,
        },
      ],
    });

    await fixture.whenStable();
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('101');
    expect(texto).toContain('348.00 USD');
    expect(texto).toContain('Desglose por noche');
  });

  it('avisa cuando el tipo no tiene precio (RN-04)', async () => {
    const fixture = await preparar();
    fixture.componentInstance.buscar();

    http.expectOne((req) => req.url === '/api/disponibilidad').flush({
      desde: '2026-11-20',
      hasta: '2026-11-23',
      noches: 3,
      moneda: 'USD',
      habitaciones: [
        {
          habitacionId: '9',
          numero: '999',
          tipoCodigo: 'SINPRECIO',
          tipoNombre: 'Tipo sin precio',
          tarifaCodigo: 'TAR-SIN-PRECIO',
          noches: 3,
          preciosPorNoche: [],
          subtotal: null,
          impuestos: null,
          total: null,
          sinPrecio: true,
          nochesSinPrecio: ['2026-11-20', '2026-11-21', '2026-11-22'],
          estanciaValida: true,
          estanciaMinima: 1,
        },
      ],
    });

    await fixture.whenStable();
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('RN-04');
    expect(texto).toContain('—');
  });
});
