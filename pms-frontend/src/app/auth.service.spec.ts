import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';

import { autenticadoGuard, permisoGuard } from './auth.guard';
import { authInterceptor } from './auth.interceptor';
import { AuthService, UsuarioSesion } from './auth.service';

const SESION: UsuarioSesion = {
  token: 'jwt-ya-emitido',
  tipo: 'Bearer',
  id: 'usuario-1',
  nombreUsuario: 'gerente',
  permisos: ['ESTANCIA_LEER'],
};

describe('AuthService y autorización cliente S4.1', () => {
  let auth: AuthService;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
  });

  afterEach(() => {
    http.verify();
    sessionStorage.clear();
  });

  it('GET sesión conserva el token emitido y sustituye identidad y permisos por los autoritativos', () => {
    auth.sesion.set(SESION);

    auth.refrescarSesion().subscribe();
    const peticion = http.expectOne('/api/auth/sesion');
    expect(peticion.request.headers.get('Authorization')).toBe('Bearer jwt-ya-emitido');
    peticion.flush({
      id: 'usuario-1',
      nombreUsuario: 'gerente_actual',
      permisos: ['REPORTE_VER'],
    });

    expect(auth.sesion()).toEqual({
      ...SESION,
      nombreUsuario: 'gerente_actual',
      permisos: ['REPORTE_VER'],
    });
    expect(JSON.parse(sessionStorage.getItem('pms.sesion') ?? '{}').token).toBe('jwt-ya-emitido');
  });

  it('un 401 limpia sesión y redirige; un 403 conserva la sesión', async () => {
    auth.sesion.set(SESION);
    const navegar = vi.spyOn(router, 'navigate').mockResolvedValue(true);

    auth.refrescarSesion().subscribe({ error: () => undefined });
    http.expectOne('/api/auth/sesion').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(auth.sesion()).toBeNull();
    expect(navegar).toHaveBeenCalledWith(['/login']);

    auth.sesion.set(SESION);
    auth.refrescarSesion().subscribe({ error: () => undefined });
    http.expectOne('/api/auth/sesion').flush(null, { status: 403, statusText: 'Forbidden' });
    expect(auth.sesion()).toEqual(SESION);
  });

  it('un 401 público no cierra la sesión ni sustituye la credencial pública por el JWT', () => {
    auth.sesion.set(SESION);
    const navegar = vi.spyOn(router, 'navigate').mockResolvedValue(true);
    const cliente = TestBed.inject(HttpClient);

    cliente.get('/api/publico/pre-registros', {
      headers: { Authorization: 'Publico token-publico' },
    }).subscribe({ error: () => undefined });
    const peticion = http.expectOne('/api/publico/pre-registros');
    expect(peticion.request.headers.get('Authorization')).toBe('Publico token-publico');
    peticion.flush(null, { status: 401, statusText: 'Unauthorized' });

    expect(auth.sesion()).toEqual(SESION);
    expect(navegar).not.toHaveBeenCalled();
  });

  it('los guards distinguen ausencia de sesión y permiso vigente', () => {
    const anonimo = TestBed.runInInjectionContext(() => autenticadoGuard({} as never, {} as never));
    expect(anonimo.toString()).toBe('/login');

    auth.sesion.set(SESION);
    expect(TestBed.runInInjectionContext(() =>
      permisoGuard('ESTANCIA_LEER')({} as never, {} as never))).toBe(true);
    const sinPermiso = TestBed.runInInjectionContext(() =>
      permisoGuard('USUARIO_ADMINISTRAR')({} as never, {} as never));
    expect(sinPermiso.toString()).toBe('/');
  });
});
