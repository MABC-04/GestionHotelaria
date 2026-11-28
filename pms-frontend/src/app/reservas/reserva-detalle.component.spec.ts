import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { ReservaDetalleComponent } from './reserva-detalle.component';

describe('ReservaDetalleComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [ReservaDetalleComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'reserva-1' }) } },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('muestra el detalle y permite cancelar', async () => {
    const fixture = TestBed.createComponent(ReservaDetalleComponent);
    fixture.detectChanges();

    http.expectOne('/api/reservas/reserva-1').flush({
      id: 'reserva-1',
      codigoConfirmacion: 'ABC12345',
      fechaEntrada: '2026-11-20',
      fechaSalida: '2026-11-23',
      estado: 'CONFIRMADA',
      titular: 'Ana Torres',
      adultos: 2,
      ninos: 0,
      descuentoPorcentaje: 0,
      total: 348,
      tipoGarantia: 'TARJETA',
      horaLimiteLlegada: null,
      politicaCancelacion: 'MODERADA',
      cargoCancelacion: 0,
      motivoCancelacion: null,
      lineas: [],
    });

    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('ABC12345');

    const promptOriginal = window.prompt;
    window.prompt = () => 'Cambio de planes';
    fixture.componentInstance.cancelar();
    window.prompt = promptOriginal;

    http.expectOne('/api/reservas/reserva-1/cancelar').flush({
      id: 'reserva-1', estado: 'CANCELADA', cargo: 116,
    });
    http.expectOne('/api/reservas/reserva-1').flush({
      id: 'reserva-1',
      codigoConfirmacion: 'ABC12345',
      fechaEntrada: '2026-11-20',
      fechaSalida: '2026-11-23',
      estado: 'CANCELADA',
      titular: 'Ana Torres',
      adultos: 2,
      ninos: 0,
      descuentoPorcentaje: 0,
      total: 348,
      tipoGarantia: 'TARJETA',
      horaLimiteLlegada: null,
      politicaCancelacion: 'MODERADA',
      cargoCancelacion: 116,
      motivoCancelacion: 'Cambio de planes',
      lineas: [],
    });
    await fixture.whenStable();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('116.00');
  });
});
