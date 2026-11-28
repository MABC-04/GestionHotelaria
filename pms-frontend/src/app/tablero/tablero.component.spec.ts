import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { TableroComponent } from './tablero.component';

describe('TableroComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TableroComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('muestra la ocupación, la limpieza y las llegadas del día', async () => {
    const fixture = TestBed.createComponent(TableroComponent);
    fixture.detectChanges();

    http.expectOne('/api/tablero').flush({
      fecha: '2026-11-18',
      habitacionesTotales: 4,
      ocupadas: 1,
      libres: 3,
      porcentajeOcupacion: 25,
      porEstadoLimpieza: { LIMPIA: 3, INSPECCIONADA: 1 },
      llegadas: [
        {
          codigoConfirmacion: 'ABC12345',
          huesped: 'Ana Torres',
          habitaciones: '101',
          estado: 'CONFIRMADA',
        },
      ],
      salidas: [],
    });

    await fixture.whenStable();
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('1 / 4');
    expect(texto).toContain('25 %');
    expect(texto).toContain('INSPECCIONADA');
    expect(texto).toContain('Ana Torres');
    expect(texto).toContain('Sin salidas previstas.');
  });
});
