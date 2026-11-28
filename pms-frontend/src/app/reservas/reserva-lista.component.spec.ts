import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { ReservaListaComponent } from './reserva-lista.component';

describe('ReservaListaComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReservaListaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lista las reservas con su código y total', async () => {
    const fixture = TestBed.createComponent(ReservaListaComponent);
    fixture.detectChanges();

    http.expectOne('/api/reservas').flush([
      {
        id: '1',
        codigoConfirmacion: 'ABC12345',
        fechaEntrada: '2026-11-20',
        fechaSalida: '2026-11-23',
        estado: 'PENDIENTE',
        titular: 'Ana Torres',
        habitacion: '101',
        total: 348,
      },
    ]);

    await fixture.whenStable();
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('ABC12345');
    expect(texto).toContain('Ana Torres');
    expect(texto).toContain('348.00');
  });
});
