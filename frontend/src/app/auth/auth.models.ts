export interface User { id: string; email: string; name: string; role: string; verified: boolean; }
export interface AuthResponse { token: string; tokenType: string; user: User; }
export interface LoginRequest { email: string; password: string; }
export interface RegisterRequest { email: string; password: string; name: string; }