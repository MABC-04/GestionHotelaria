import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { AuthService } from '../auth.service';
import { LimpiezaComponent } from './limpieza.component';

describe('LimpiezaComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    vi.useFakeTimers();
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [LimpiezaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    http.verify();
    vi.useRealTimers();
  });

  function darPermiso(): void {
    TestBed.inject(AuthService).sesion.set({
      token: 'token',
      tipo: 'LIMPIEZA',
      nombreUsuario: 'limpieza',
      id: 'usuario-1',
      permisos: ['HABITACION_ESTADO_CAMBIAR'],
    });
  }

  it('respeta el orden recibido, calcula la transición y aplica el PATCH inmediatamente', () => {
    darPermiso();
    const fixture = TestBed.createComponent(LimpiezaComponent);
    fixture.detectChanges();
    vi.advanceTimersByTime(0);
    http.expectOne('/api/limpieza').flush([
      {
        habitacionId: 'hab-9',
        numero: '209',
        piso: 2,
        estado: 'SUCIA',
        proximaLlegadaConfirmada: '2026-11-29T18:00:00Z',
      },
      {
        habitacionId: 'hab-1',
        numero: '101',
        piso: 1,
        estado: 'LIMPIA',
        proximaLlegadaConfirmada: null,
      },
    ]);
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto.indexOf('Habitación 209')).toBeLessThan(texto.indexOf('Habitación 101'));
    expect(fixture.componentInstance.siguiente('SUCIA')).toBe('EN_LIMPIEZA');
    fixture.componentInstance.avanzar(fixture.componentInstance.tareas()[0], 'EN_LIMPIEZA');
    const cambio = http.expectOne('/api/habitaciones/hab-9/estado-limpieza');
    expect(cambio.request.method).toBe('PATCH');
    expect(cambio.request.body).toEqual({ estado: 'EN_LIMPIEZA' });
    cambio.flush({
      habitacionId: 'hab-9',
      numero: '209',
      piso: 2,
      estado: 'EN_LIMPIEZA',
      proximaLlegadaConfirmada: '2026-11-29T18:00:00Z',
    });
    expect(fixture.componentInstance.tareas()[0].estado).toBe('EN_LIMPIEZA');
  });

  it('hace polling cada 3 s con exhaustMap, continúa tras error y se libera al destruir', () => {
    const fixture = TestBed.createComponent(LimpiezaComponent);
    fixture.detectChanges();
    vi.advanceTimersByTime(0);
    const pendiente = http.expectOne('/api/limpieza');

    vi.advanceTimersByTime(6000);
    http.expectNone('/api/limpieza');
    pendiente.flush([]);

    vi.advanceTimersByTime(3000);
    http.expectOne('/api/limpieza')
      .flush(null, { status: 500, statusText: 'Server Error' });
    expect(fixture.componentInstance.error()).toBe('No se pudo actualizar la cola de limpieza.');

    vi.advanceTimersByTime(3000);
    http.expectOne('/api/limpieza').flush([]);
    expect(fixture.componentInstance.error()).toBeNull();

    fixture.destroy();
    vi.advanceTimersByTime(9000);
    http.expectNone('/api/limpieza');
  });
});
