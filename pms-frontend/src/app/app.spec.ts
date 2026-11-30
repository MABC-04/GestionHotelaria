import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { App } from './app';

describe('App', () => {
  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  afterEach(() => TestBed.inject(HttpTestingController).verify());

  it('se crea', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('muestra la marca y el contexto de la entrega', async () => {
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    const texto = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(texto).toContain('Reservas hoteleras');
    expect(texto).toContain('Hotel Andino');
    expect(texto).toContain('Acceder');
  });

  it('al arrancar con sesión persistida refresca permisos sin cambiar el token', () => {
    sessionStorage.setItem('pms.sesion', JSON.stringify({
      token: 'token-persistido',
      tipo: 'Bearer',
      nombreUsuario: 'gerente',
      id: 'usuario-1',
      permisos: ['ESTANCIA_LEER'],
    }));
    const fixture = TestBed.createComponent(App);
    fixture.detectChanges();

    TestBed.inject(HttpTestingController).expectOne('/api/auth/sesion').flush({
      nombreUsuario: 'gerente',
      id: 'usuario-1',
      permisos: ['REPORTE_VER'],
    });

    expect(fixture.componentInstance.auth.sesion()?.token).toBe('token-persistido');
    expect(fixture.componentInstance.auth.sesion()?.permisos).toEqual(['REPORTE_VER']);
  });
});
