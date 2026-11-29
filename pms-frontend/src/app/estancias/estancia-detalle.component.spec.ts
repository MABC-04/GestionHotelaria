import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';

import { AuthService } from '../auth.service';
import { Estancia } from '../estancia.service';
import { EstanciaDetalleComponent } from './estancia-detalle.component';

describe('EstanciaDetalleComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [EstanciaDetalleComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'estancia-1' }) } },
        },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  function estancia(cambios: Partial<Estancia> = {}): Estancia {
    return {
      id: 'estancia-1',
      reserva: {
        id: 'reserva-1',
        codigoConfirmacion: 'ABC12345',
        estado: 'HOSPEDADA',
        fechaEntrada: '2026-11-20',
        fechaSalida: '2026-11-23',
      },
      habitacion: { id: 'hab-1', numero: '101', estadoLimpieza: 'INSPECCIONADA' },
      llegadaReal: '2026-11-20T15:00:00Z',
      salidaReal: null,
      folioId: 'folio-1',
      estadoFolio: 'ABIERTO',
      saldo: 80,
      movimientos: [],
      ...cambios,
    };
  }

  function permisos(...lista: string[]): void {
    TestBed.inject(AuthService).sesion.set({
      token: 'token',
      tipo: 'RECEPCIONISTA',
      nombreUsuario: 'recepcion',
      id: 'usuario-1',
      permisos: lista,
    });
  }

  function crear(cambios: Partial<Estancia> = {}) {
    const fixture = TestBed.createComponent(EstanciaDetalleComponent);
    fixture.detectChanges();
    http.expectOne('/api/estancias/estancia-1').flush(estancia(cambios));
    fixture.detectChanges();
    return fixture;
  }

  it('registra un pago válido una sola vez y actualiza el saldo informado por backend', () => {
    permisos('FOLIO_MODIFICAR');
    const fixture = crear();
    const componente = fixture.componentInstance;
    componente.metodoPago.set('TARJETA');
    componente.montoPago.set('30.50');
    componente.referenciaPago.set(' POS-22 ');

    componente.registrarPago();
    componente.registrarPago();
    const pago = http.expectOne('/api/folios/folio-1/pagos');
    expect(pago.request.body).toEqual({
      operacionId: expect.stringMatching(/^[0-9a-f-]{36}$/i),
      metodo: 'TARJETA',
      monto: 30.5,
      referencia: 'POS-22',
    });
    pago.flush({ id: 'mov-1' });
    http.expectOne('/api/estancias/estancia-1').flush(estancia({ saldo: 49.5 }));
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('49.50');
    expect(componente.enviando()).toBe(false);
  });

  it('reutiliza operacionId tras error de comunicación y crea otro al cambiar el cargo', () => {
    permisos('FOLIO_MODIFICAR');
    const fixture = crear();
    const componente = fixture.componentInstance;
    componente.conceptoCargo.set('Minibar');
    componente.montoCargo.set('12');

    componente.registrarCargo();
    const primero = http.expectOne('/api/folios/folio-1/cargos');
    const primerBody = { ...primero.request.body };
    primero.error(new ProgressEvent('error'));
    expect(componente.error()).toContain('No fue posible comunicarse');

    componente.registrarCargo();
    const reintento = http.expectOne('/api/folios/folio-1/cargos');
    expect(reintento.request.body).toEqual(primerBody);
    reintento.error(new ProgressEvent('error'));

    componente.montoCargo.set('13');
    componente.registrarCargo();
    const modificado = http.expectOne('/api/folios/folio-1/cargos');
    expect(modificado.request.body.operacionId).not.toBe(primerBody.operacionId);
    expect(modificado.request.body).toMatchObject({ concepto: 'Minibar', monto: 13 });
    modificado.error(new ProgressEvent('error'));
  });

  it('envía motivos de check-out y muestra el comprobante explícitamente no fiscal', () => {
    permisos('CHECKOUT_REALIZAR', 'ESTANCIA_EXCEPCION_AUTORIZAR', 'FOLIO_LEER');
    const fixture = crear();
    const componente = fixture.componentInstance;
    componente.motivoSalidaTardia.set('  Salida autorizada ');
    componente.motivoSaldoPendiente.set(' ');

    componente.checkOut();
    const salida = http.expectOne('/api/estancias/estancia-1/check-out');
    expect(salida.request.body).toEqual({
      motivoSalidaTardia: 'Salida autorizada',
      motivoSaldoPendiente: null,
    });
    salida.flush(estancia({
      salidaReal: '2026-11-23T13:00:00Z',
      estadoFolio: 'CERRADO',
      saldo: 0,
    }));
    http.expectOne('/api/folios/folio-1/comprobante').flush({
      folioId: 'folio-1',
      estanciaId: 'estancia-1',
      codigoReserva: 'ABC12345',
      habitacion: '101',
      estado: 'CERRADO',
      saldo: 0,
      llegadaReal: '2026-11-20T15:00:00Z',
      salidaReal: '2026-11-23T13:00:00Z',
      fiscal: false,
      leyenda: 'Documento interno sin validez fiscal',
      movimientos: [],
    });
    fixture.detectChanges();

    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('No fiscal');
    expect(texto).toContain('Documento interno sin validez fiscal');
  });

  it('oculta cargo, pago y check-out cuando faltan permisos', () => {
    const fixture = crear();
    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).not.toContain('Registrar cargo');
    expect(texto).not.toContain('Registrar pago');
    expect(texto).not.toContain('Registrar check-out');
  });
});
