import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Rol, Usuario } from '../administracion.service';
import { RolesComponent } from './roles.component';

const CATALOGO = ['USUARIO_ADMINISTRAR', 'RESERVA_CREAR', 'CHECKIN_REALIZAR'];

const ROLES: Rol[] = [
  { id: 'rol-1', nombre: 'Administrador', permisos: ['USUARIO_ADMINISTRAR', 'RESERVA_CREAR'] },
  { id: 'rol-2', nombre: 'Recepcion', permisos: ['CHECKIN_REALIZAR'] },
];

const USUARIOS: Usuario[] = [
  {
    id: 'usuario-1',
    nombreUsuario: 'admin',
    correo: 'admin@hotel.test',
    activo: true,
    rolId: 'rol-1',
    rolNombre: 'Administrador',
    permisos: CATALOGO,
  },
];

function sesion(permisos: string[]): void {
  sessionStorage.setItem(
    'pms.sesion',
    JSON.stringify({
      token: 'token-de-prueba',
      tipo: 'EMPLEADO',
      nombreUsuario: 'admin',
      id: 'usuario-1',
      permisos,
    }),
  );
}

function textoDe(fixture: ComponentFixture<RolesComponent>): string {
  return (fixture.nativeElement as HTMLElement).textContent ?? '';
}

function cargar(fixture: ComponentFixture<RolesComponent>): void {
  fixture.detectChanges();
  http.expectOne('/api/permisos').flush(CATALOGO);
  http.expectOne('/api/roles').flush(ROLES);
  http.expectOne('/api/usuarios').flush(USUARIOS);
  fixture.detectChanges();
}

let http: HttpTestingController;

describe('RolesComponent', () => {
  beforeEach(async () => {
    sessionStorage.clear();
    sesion(['USUARIO_ADMINISTRAR']);
    await TestBed.configureTestingModule({
      imports: [RolesComponent],
      providers: [provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => {
    sessionStorage.clear();
    http.verify();
  });

  it('muestra roles, usuarios y las casillas del catálogo de permisos', () => {
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);

    const texto = textoDe(fixture);
    expect(texto).toContain('Administrador');
    expect(texto).toContain('Recepcion');
    expect(texto).toContain('admin@hotel.test');
    expect(texto).toContain('USUARIO_ADMINISTRAR');
    expect(texto).toContain('CHECKIN_REALIZAR');
    expect(texto).toContain('Los permisos afectan a la próxima sesión (re-login).');
    expect(texto).toContain('Guardar permisos');

    const casillas = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>(
      'article.rol:first-of-type input[type="checkbox"]',
    );
    expect(casillas.length).toBe(CATALOGO.length);
    expect(casillas[0].checked).toBe(true);
    expect(casillas[1].checked).toBe(true);
    expect(casillas[2].checked).toBe(false);
  });

  it('guarda los permisos marcados y actualiza el rol', async () => {
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);

    fixture.componentInstance.alternar(ROLES[0], 'CHECKIN_REALIZAR', {
      target: { checked: true },
    } as unknown as Event);
    fixture.componentInstance.guardar(ROLES[0]);

    const peticion = http.expectOne('/api/roles/rol-1/permisos');
    expect(peticion.request.method).toBe('PUT');
    expect(peticion.request.body).toEqual({
      permisos: ['USUARIO_ADMINISTRAR', 'RESERVA_CREAR', 'CHECKIN_REALIZAR'],
    });
    peticion.flush({
      id: 'rol-1',
      nombre: 'Administrador',
      permisos: ['USUARIO_ADMINISTRAR', 'RESERVA_CREAR', 'CHECKIN_REALIZAR'],
    });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('Permisos de «Administrador» guardados.');
    expect(textoDe(fixture)).toContain('3 permisos');
  });

  it('oculta la acción de guardar si falta USUARIO_ADMINISTRAR', () => {
    sessionStorage.clear();
    sesion(['RESERVA_CREAR']);
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);

    expect(textoDe(fixture)).not.toContain('Guardar permisos');
    const casillas = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>(
      'input[type="checkbox"]',
    );
    expect(casillas.length).toBeGreaterThan(0);
    expect(casillas[0].disabled).toBe(true);
  });

  it('muestra un aviso de error si falla el guardado', async () => {
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);

    fixture.componentInstance.guardar(ROLES[0]);
    http.expectOne('/api/roles/rol-1/permisos').flush('fallo', {
      status: 500,
      statusText: 'Server Error',
    });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('No se pudieron guardar los permisos del rol.');
  });
});
