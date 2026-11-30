import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { PreRegistroPublicoComponent } from './pre-registro-publico.component';

describe('PreRegistroPublicoComponent S5.3', () => {
  let fixture: ComponentFixture<PreRegistroPublicoComponent>;
  let http: HttpTestingController;

  const token = 'token-publico-de-preregistro-123456';

  afterEach(() => {
    fixture?.destroy();
    http?.verify();
    window.history.replaceState(null, '', '/');
  });

  async function crear(): Promise<void> {
    await TestBed.configureTestingModule({
      imports: [PreRegistroPublicoComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PreRegistroPublicoComponent);
    fixture.detectChanges();
  }

  it('lee el token del fragmento, lo retira de la URL y completa el pre-registro', async () => {
    window.history.replaceState(null, '', `/pre-registro#${token}`);
    await crear();

    const consulta = http.expectOne('/api/publico/pre-registros');
    expect(consulta.request.headers.get('Authorization')).toBe(`Publico ${token}`);
    expect(window.location.hash).toBe('');
    consulta.flush({
      estado: 'BORRADOR',
      llegadaEstimada: null,
      aceptaCondiciones: false,
      versionTerminos: null,
    });
    fixture.detectChanges();

    const componente = fixture.componentInstance;
    expect(componente.vista()).toBe('formulario');
    componente.formulario.patchValue({ llegadaEstimada: '18:30', aceptaCondiciones: true });
    componente.completar();

    const envio = http.expectOne('/api/publico/pre-registros');
    expect(envio.request.method).toBe('PUT');
    expect(envio.request.headers.get('Authorization')).toBe(`Publico ${token}`);
    expect(envio.request.headers.get('Idempotency-Key')).toBeTruthy();
    expect(envio.request.body).toEqual({
      llegadaEstimada: '18:30',
      aceptaCondiciones: true,
      versionTerminos: 'v1',
    });
    envio.flush({
      estado: 'COMPLETADO',
      llegadaEstimada: '18:30',
      aceptaCondiciones: true,
      versionTerminos: 'v1',
    });
    fixture.detectChanges();

    expect(componente.vista()).toBe('completado');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Pre-registro completado');
  });

  it('rechaza un enlace inválido sin llamar al servidor', async () => {
    window.history.replaceState(null, '', '/pre-registro');
    await crear();

    expect(fixture.componentInstance.vista()).toBe('invalido');
    http.expectNone('/api/publico/pre-registros');
  });

  it('trata un 401 como enlace vencido o revocado', async () => {
    window.history.replaceState(null, '', `/pre-registro#${token}`);
    await crear();

    http.expectOne('/api/publico/pre-registros')
      .flush(null, { status: 401, statusText: 'Unauthorized' });
    fixture.detectChanges();

    expect(fixture.componentInstance.vista()).toBe('invalido');
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('inválido, venció o fue revocado');
  });
});
