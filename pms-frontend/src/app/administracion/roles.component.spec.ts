import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Rol, Usuario } from '../administracion.service';
import { RolesComponent } from './roles.component';

const CATALOGO = ['USUARIO_ADMINISTRAR', 'RESERVA_CREAR', 'CHECKIN_REALIZAR'];

const ROLES: Rol[] = [
  { id: 'rol-1', nombre: 'Administrador', permisos: ['USUARIO_ADMINISTRAR', 'RESERVA_CREAR'] },
  { id: 'rol-2', nombre: 'Recepcion', permisos: ['CHECKIN_REALIZAR'] },
  { id: 'rol-sistema', nombre: 'SISTEMA', permisos: [] },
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
  {
    id: '00000000-0000-0000-0000-000000000803',
    nombreUsuario: 'sistema_job',
    correo: 'sistema@pms.invalid',
    activo: false,
    rolId: 'rol-sistema',
    rolNombre: 'SISTEMA',
    permisos: [],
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
    sesion(CATALOGO);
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
    const correo = (fixture.nativeElement as HTMLElement)
      .querySelector<HTMLInputElement>('#correo-usuario-1');
    expect(correo?.value).toBe('admin@hotel.test');
    expect(texto).toContain('USUARIO_ADMINISTRAR');
    expect(texto).toContain('CHECKIN_REALIZAR');
    expect(texto).toContain('actualizan los permisos de esta sesión inmediatamente');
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
    http.expectOne('/api/auth/sesion').flush({
      id: 'usuario-1', nombreUsuario: 'admin', permisos: CATALOGO,
    });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(textoDe(fixture)).toContain('Permisos de «Administrador» guardados.');
    expect(textoDe(fixture)).toContain('3 permisos');
  });

  it('impide conceder permisos que el actor no posee', () => {
    sessionStorage.clear();
    sesion(['RESERVA_CREAR']);
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);

    const casillas = (fixture.nativeElement as HTMLElement).querySelectorAll<HTMLInputElement>(
      'input[type="checkbox"]',
    );
    expect(casillas.length).toBeGreaterThan(0);
    expect([...casillas].find((casilla) => casilla.parentElement?.textContent?.includes('CHECKIN_REALIZAR'))?.disabled)
      .toBe(true);
    expect(fixture.componentInstance.rolesAsignables().map((rol) => rol.id)).toEqual([]);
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

  it('crea una sola vez, limpia la contraseña y refresca la sesión autoritativa', () => {
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);
    fixture.componentInstance.nuevo.set({
      nombreUsuario: '  auditor  ',
      correo: '  auditor@example.test  ',
      rolId: 'rol-2',
      contrasenaInicial: 'Clave-segura-123',
    });

    fixture.componentInstance.crear();
    fixture.componentInstance.crear();
    const alta = http.expectOne('/api/usuarios');
    expect(alta.request.body).toEqual({
      nombreUsuario: 'auditor',
      correo: 'auditor@example.test',
      rolId: 'rol-2',
      contrasenaInicial: 'Clave-segura-123',
    });
    alta.flush({
      id: 'usuario-2', nombreUsuario: 'auditor', correo: 'auditor@example.test',
      activo: true, rolId: 'rol-2', rolNombre: 'Recepcion', permisos: ['CHECKIN_REALIZAR'],
    });
    http.expectOne('/api/auth/sesion').flush({
      id: 'usuario-1', nombreUsuario: 'admin', permisos: CATALOGO,
    });

    expect(fixture.componentInstance.nuevo().contrasenaInicial).toBe('');
    expect(fixture.componentInstance.usuarios().some((usuario) => usuario.id === 'usuario-2')).toBe(true);
  });

  it('edita datos, asigna rol y cambia estado, refrescando sesión después de cada operación', () => {
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);
    const original = USUARIOS[0];
    fixture.componentInstance.cambiarEdicion(original.id, 'nombreUsuario', {
      target: { value: 'admin_editado' },
    } as unknown as Event);
    fixture.componentInstance.guardarUsuario(original);
    const edicion = http.expectOne('/api/usuarios/usuario-1');
    expect(edicion.request.method).toBe('PATCH');
    expect(edicion.request.body).toEqual({
      nombreUsuario: 'admin_editado', correo: 'admin@hotel.test',
    });
    edicion.flush({ ...original, nombreUsuario: 'admin_editado' });
    http.expectOne('/api/auth/sesion').flush({
      id: 'usuario-1', nombreUsuario: 'admin_editado', permisos: CATALOGO,
    });

    const editado = fixture.componentInstance.usuarios().find((usuario) => usuario.id === original.id)!;
    fixture.componentInstance.cambiarEdicion(original.id, 'rolId', {
      target: { value: 'rol-2' },
    } as unknown as Event);
    fixture.componentInstance.asignarRol(editado);
    const rol = http.expectOne('/api/usuarios/usuario-1/rol');
    expect(rol.request.method).toBe('PUT');
    expect(rol.request.body).toEqual({ rolId: 'rol-2' });
    rol.flush({ ...editado, rolId: 'rol-2', rolNombre: 'Recepcion', permisos: ['CHECKIN_REALIZAR'] });
    http.expectOne('/api/auth/sesion').flush({
      id: 'usuario-1', nombreUsuario: 'admin_editado', permisos: ['CHECKIN_REALIZAR'],
    });

    const reasignado = fixture.componentInstance.usuarios().find((usuario) => usuario.id === original.id)!;
    fixture.componentInstance.cambiarEstado(reasignado);
    const estado = http.expectOne('/api/usuarios/usuario-1/estado');
    expect(estado.request.method).toBe('PATCH');
    expect(estado.request.body).toEqual({ activo: false });
    estado.flush({ ...reasignado, activo: false });
    http.expectOne('/api/auth/sesion').flush({
      id: 'usuario-1', nombreUsuario: 'admin_editado', permisos: ['CHECKIN_REALIZAR'],
    });
    expect(fixture.componentInstance.usuarios().find((usuario) => usuario.id === original.id)?.activo).toBe(false);
  });

  it('marca SISTEMA como protegido y no emite mutaciones aunque se invoquen las acciones', () => {
    const fixture = TestBed.createComponent(RolesComponent);
    cargar(fixture);
    const sistema = USUARIOS[1];
    expect(textoDe(fixture)).toContain('SISTEMA · protegido');

    fixture.componentInstance.guardarUsuario(sistema);
    fixture.componentInstance.asignarRol(sistema);
    fixture.componentInstance.cambiarEstado(sistema);

    http.expectNone((peticion) => peticion.url.includes('00000000-0000-0000-0000-000000000803'));
  });
});
