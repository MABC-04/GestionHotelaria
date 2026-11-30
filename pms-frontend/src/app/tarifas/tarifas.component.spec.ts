import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { TarifasComponent } from './tarifas.component';

describe('TarifasComponent D0.2', () => {
  let fixture: ComponentFixture<TarifasComponent>;
  let http: HttpTestingController;

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  it('permite solo lectura cuando falta TARIFA_MODIFICAR', async () => {
    await crearFixture(['REPORTE_VER']);
    expect(fixture.componentInstance.puedeModificar()).toBe(false);
    expect((fixture.nativeElement as HTMLElement).querySelector('form')).toBeNull();

    fixture.componentInstance.editar(tarifa());
    fixture.componentInstance.cambiarEstado(tarifa());
    http.expectNone('/api/tarifas/tar-1');
    http.expectNone('/api/tarifas/tar-1/estado');
  });

  it('valida importe, vigencia y estancia antes de enviar', async () => {
    await crearFixture(['TARIFA_MODIFICAR']);
    fixture.componentInstance.formulario.patchValue({
      codigo: 'PRUEBA',
      nombre: 'Tarifa',
      politicaCodigo: 'MODERADA',
      vigenciaInicio: '2027-02-01',
      vigenciaFin: '2027-01-31',
      estanciaMinima: 3,
      estanciaMaxima: 2,
      montoPorNoche: 0,
    });

    fixture.componentInstance.guardar();

    expect(fixture.componentInstance.formulario.hasError('vigencia')).toBe(true);
    expect(fixture.componentInstance.formulario.hasError('estancia')).toBe(true);
    expect(fixture.componentInstance.formulario.controls.montoPorNoche.hasError('min')).toBe(true);
    expect(fixture.componentInstance.error()).toContain('Revisa los campos');
    http.expectNone((peticion) => peticion.method === 'POST');
  });

  it('evita doble envío y muestra el conflicto 409 sin perder el formulario', async () => {
    await crearFixture(['TARIFA_MODIFICAR']);
    fixture.componentInstance.formulario.setValue({
      codigo: 'PRUEBA',
      nombre: 'Tarifa prueba',
      tipoCodigo: 'DOBLE',
      politicaCodigo: 'MODERADA',
      plan: 'DESAYUNO',
      vigenciaInicio: '2027-01-01',
      vigenciaFin: '2027-01-31',
      estanciaMinima: 1,
      estanciaMaxima: 0,
      cierreLlegadaDias: 0,
      cierreSalidaDias: 0,
      montoPorNoche: 125.5,
      impuestoPorcentaje: 16,
    });

    fixture.componentInstance.guardar();
    fixture.componentInstance.guardar();

    const peticion = http.expectOne('/api/tarifas');
    expect(peticion.request.method).toBe('POST');
    expect(peticion.request.body.cierreSalidaDias).toBe(0);
    http.expectNone((solicitud) => solicitud.url === '/api/tarifas' && solicitud !== peticion.request);
    peticion.flush({
      codigo: 'CONFLICTO_TARIFA_SOLAPADA',
      mensaje: 'Ya existe una tarifa activa para ese tipo, plan y vigencia.',
    }, { status: 409, statusText: 'Conflict' });

    expect(fixture.componentInstance.enviando()).toBe(false);
    expect(fixture.componentInstance.error()).toContain('Ya existe una tarifa activa');
    expect(fixture.componentInstance.formulario.controls.codigo.value).toBe('PRUEBA');
  });

  it('carga detalle para editar y bloquea doble cambio de estado', async () => {
    await crearFixture(['TARIFA_MODIFICAR']);
    fixture.componentInstance.editar(tarifa());
    http.expectOne('/api/tarifas/tar-1').flush(tarifa());
    expect(fixture.componentInstance.editandoId()).toBe('tar-1');
    expect(fixture.componentInstance.formulario.controls.montoPorNoche.value).toBe(125.5);

    fixture.componentInstance.cambiarEstado(tarifa());
    fixture.componentInstance.cambiarEstado(tarifa());
    const estado = http.expectOne('/api/tarifas/tar-1/estado');
    expect(estado.request.body).toEqual({ activa: false });
    estado.flush({ ...tarifa(), activa: false });
    http.expectOne('/api/tarifas').flush([{ ...tarifa(), activa: false }]);
  });

  async function crearFixture(permisos: string[]): Promise<void> {
    sessionStorage.setItem('pms.sesion', JSON.stringify({
      token: 'token-prueba',
      tipo: 'Bearer',
      nombreUsuario: 'qa',
      id: 'usuario-1',
      permisos,
    }));
    await TestBed.configureTestingModule({
      imports: [TarifasComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TarifasComponent);
    fixture.detectChanges();
    http.expectOne('/api/tarifas').flush([tarifa()]);
    fixture.detectChanges();
  }

  function tarifa() {
    return {
      id: 'tar-1',
      codigo: 'PRUEBA',
      nombre: 'Tarifa prueba',
      tipoCodigo: 'DOBLE',
      politicaCodigo: 'MODERADA',
      plan: 'DESAYUNO',
      vigenciaInicio: '2027-01-01',
      vigenciaFin: '2027-01-31',
      estanciaMinima: 1,
      estanciaMaxima: 0,
      cierreLlegadaDias: 0,
      cierreSalidaDias: 0,
      montoPorNoche: 125.5,
      impuestoPorcentaje: 16,
      horasLimite: 48,
      cargoNoches: 1,
      cargoPorcentaje: 0,
      reembolsable: true,
      activa: true,
    };
  }
});
