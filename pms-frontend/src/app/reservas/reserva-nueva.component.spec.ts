import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap } from '@angular/router';

import { ReservaNuevaComponent } from './reserva-nueva.component';

describe('ReservaNuevaComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReservaNuevaComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Router, useValue: { navigate: () => Promise.resolve(true) } },
        {
          provide: ActivatedRoute,
          useValue: {
            snapshot: {
              queryParamMap: convertToParamMap({
                habitacion: 'hab-101',
                numero: '101',
                desde: '2026-11-20',
                hasta: '2026-11-23',
              }),
            },
          },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('envía la habitación preseleccionada al crear la reserva', () => {
    const fixture = TestBed.createComponent(ReservaNuevaComponent);
    fixture.detectChanges();

    fixture.componentInstance.crear();

    const peticion = http.expectOne('/api/reservas');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body.habitacionId).toBe('hab-101');
    expect(peticion.request.body.tipoGarantia).toBe('TARJETA');
    peticion.flush({ id: '1', codigoConfirmacion: 'ABC12345' });
  });
});
