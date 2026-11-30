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

function pagina(contenido = ENTRADAS, numero = 0, totalPaginas = 1) {
  return {
    contenido,
    pagina: numero,
    tamano: 25,
    totalElementos: totalPaginas === 1 ? contenido.length : 30,
    totalPaginas,
    primera: numero === 0,
    ultima: numero + 1 >= totalPaginas,
  };
}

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
    http.expectOne('/api/bitacora?pagina=0&tamano=25').flush(pagina());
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

  it('aplica filtros de entidad, actor, acción, fechas y paginación', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?pagina=0&tamano=25').flush(pagina());

    fixture.componentInstance.entidad.set('reserva');
    fixture.componentInstance.actor.set('auditor');
    fixture.componentInstance.accion.set('MODIFICAR');
    fixture.componentInstance.desde.set('2026-11-01');
    fixture.componentInstance.hasta.set('2026-11-30');
    fixture.componentInstance.tamano.set(10);
    fixture.componentInstance.consultar();

    const peticion = http.expectOne(
      '/api/bitacora?entidad=reserva&actor=auditor&accion=MODIFICAR&desde=2026-11-01&hasta=2026-11-30&pagina=0&tamano=10',
    );
    expect(peticion.request.method).toBe('GET');
    peticion.flush({ ...pagina([ENTRADAS[0]]), tamano: 10 });
    await fixture.whenStable();
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr').length).toBe(1);
    expect(textoDe(fixture)).toContain('CAMBIO_ESTADO');
  });

  it('muestra el estado vacío cuando no hay entradas', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?pagina=0&tamano=25').flush(pagina([]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain(
      'No hay entradas en la bitácora para los filtros seleccionados.',
    );
  });

  it('muestra un aviso de error si falla la consulta', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?pagina=0&tamano=25').flush('fallo', {
      status: 500,
      statusText: 'Server Error',
    });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('No se pudo cargar la bitácora.');
  });

  it('muestra literalmente la redacción enviada por el backend sin revelar valores legados', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?pagina=0&tamano=25').flush(pagina([{
        ...ENTRADAS[0],
        campo: 'correo',
        valorAnterior: '[REDACTADO]',
        valorNuevo: '[REDACTADO]',
      }]));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('[REDACTADO]');
    expect(textoDe(fixture)).not.toContain('persona@example.test');
  });

  it('navega con metadatos reales y bloquea los extremos', async () => {
    const fixture = TestBed.createComponent(BitacoraComponent);
    fixture.detectChanges();
    http.expectOne('/api/bitacora?pagina=0&tamano=25').flush(pagina(ENTRADAS, 0, 2));
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('Página 1 de 2');
    const botones = fixture.nativeElement.querySelectorAll('.paginacion button') as NodeListOf<HTMLButtonElement>;
    expect(botones[0].disabled).toBe(true);
    expect(botones[1].disabled).toBe(false);
    botones[1].click();
    http.expectOne('/api/bitacora?pagina=1&tamano=25').flush(pagina([ENTRADAS[1]], 1, 2));
  });
});
