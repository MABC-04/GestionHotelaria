import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router } from '@angular/router';

import { LoginComponent } from './login.component';

describe('LoginComponent', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [LoginComponent],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: Router, useValue: { navigate: () => Promise.resolve(true) } },
      ],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('envía las credenciales y guarda la sesión', () => {
    const fixture = TestBed.createComponent(LoginComponent);
    fixture.detectChanges();

    fixture.componentInstance.entrar();

    const peticion = http.expectOne('/api/auth/login');
    expect(peticion.request.body).toEqual({ nombreUsuario: 'gerente', clave: 'gerente123' });
    peticion.flush({
      token: 'token-de-prueba',
      tipo: 'Bearer',
      nombreUsuario: 'gerente',
      id: '00000000-0000-0000-0000-000000000801',
      permisos: ['RESERVA_CREAR'],
    });
    expect(sessionStorage.getItem('pms.sesion')).toContain('token-de-prueba');
  });
});
