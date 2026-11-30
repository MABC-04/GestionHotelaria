import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';

import { PreRegistroListaComponent } from './pre-registro-lista.component';

describe('PreRegistroListaComponent S5.3', () => {
  let fixture: ComponentFixture<PreRegistroListaComponent>;
  let http: HttpTestingController;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [PreRegistroListaComponent],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PreRegistroListaComponent);
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture.destroy();
    http.verify();
  });

  it('muestra la bandeja y vuelve a consultar con el filtro de estado', () => {
    http.expectOne('/api/pre-registros').flush([{
      id: 'pre-1',
      codigoConfirmacion: 'ABC12345',
      fechaEntrada: '2027-01-10',
      estado: 'BORRADOR',
      llegadaEstimada: '18:30:00',
    }]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('ABC12345');

    fixture.componentInstance.estado.set('COMPLETADO');
    fixture.componentInstance.cargar();
    http.expectOne((peticion) => peticion.url === '/api/pre-registros'
      && peticion.params.get('estado') === 'COMPLETADO').flush([]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent)
      .toContain('No hay pre-registros para el filtro seleccionado.');
  });

  it('muestra el error del servidor sin romper la vista', () => {
    http.expectOne('/api/pre-registros').flush(
      { mensaje: 'Falta el permiso ESTANCIA_LEER' },
      { status: 403, statusText: 'Forbidden' },
    );
    fixture.detectChanges();

    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Falta el permiso ESTANCIA_LEER');
  });
});
