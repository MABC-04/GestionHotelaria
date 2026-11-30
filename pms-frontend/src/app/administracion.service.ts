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
}
