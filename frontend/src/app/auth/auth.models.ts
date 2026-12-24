export interface User { id: string; email: string; name: string; }
export interface AuthResponse { token: string; tokenType: string; user: User; }
export interface LoginRequest { email: string; password: string; }
export interface RegisterRequest { email: string; password: string; name: string; }