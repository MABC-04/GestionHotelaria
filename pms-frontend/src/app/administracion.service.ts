import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** Contrato HTTP de roles, usuarios y permisos (S4). */

export interface Rol {
  id: string;
  nombre: string;
  permisos: string[];
}

export interface Usuario {
  id: string;
  nombreUsuario: string;
  correo: string;
  activo: boolean;
  rolId: string;
  rolNombre: string;
  permisos: string[];
}

export interface CrearUsuario {
  nombreUsuario: string;
  correo: string;
  rolId: string;
  contrasenaInicial: string;
}

export interface ActualizarUsuario {
  nombreUsuario?: string;
  correo?: string;
}

@Injectable({ providedIn: 'root' })
export class AdministracionService {
  private readonly http = inject(HttpClient);

  roles(): Observable<Rol[]> {
    return this.http.get<Rol[]>('/api/roles');
  }

  usuarios(): Observable<Usuario[]> {
    return this.http.get<Usuario[]>('/api/usuarios');
  }

  permisos(): Observable<string[]> {
    return this.http.get<string[]>('/api/permisos');
  }

  cambiarPermisos(id: string, permisos: string[]): Observable<Rol> {
    return this.http.put<Rol>(`/api/roles/${id}/permisos`, { permisos });
  }

  crearUsuario(datos: CrearUsuario): Observable<Usuario> {
    return this.http.post<Usuario>('/api/usuarios', datos);
  }

  actualizarUsuario(id: string, datos: ActualizarUsuario): Observable<Usuario> {
    return this.http.patch<Usuario>(`/api/usuarios/${id}`, datos);
  }

  asignarRol(id: string, rolId: string): Observable<Usuario> {
    return this.http.put<Usuario>(`/api/usuarios/${id}/rol`, { rolId });
  }

  cambiarEstado(id: string, activo: boolean): Observable<Usuario> {
    return this.http.patch<Usuario>(`/api/usuarios/${id}/estado`, { activo });
  }
}
