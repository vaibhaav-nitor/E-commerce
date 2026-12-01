export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface ApiErrorBody {
  status: number;
  code: string;
  message: string;
  correlationId?: string;
  details?: { field: string; message: string }[];
}

export type Role = 'CUSTOMER' | 'ADMIN';

export interface User {
  id: string;
  email: string;
  firstName: string;
  lastName: string;
  phone: string | null;
  status: 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';
  roles: Role[];
  createdAt: string;
}

export interface TokenResponse {
  accessToken: string;
  expiresIn: number;
  user: User;
}

export interface AddressInput {
  label: string;
  recipient: string;
  line1: string;
  line2: string | null;
  city: string;
  state: string | null;
  postalCode: string;
  country: string;
  phone: string | null;
  defaultAddress: boolean;
}

export interface Address extends AddressInput {
  id: string;
}

export interface NamedRef {
  id: string;
  name: string;
  slug: string;
}

export type ProductStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED';

export interface ProductSummary {
  id: string;
  name: string;
  slug: string;
  category: NamedRef;
  brand: NamedRef | null;
  status: ProductStatus;
  minPrice: number | null;
  currency: string;
  imageUrl: string | null;
  defaultSku: string | null;
  variantCount: number;
}

export interface Variant {
  id: string;
  sku: string;
  name: string;
  attributes: Record<string, string>;
  price: number | null;
  currency: string;
  active: boolean;
}

export interface Product {
  id: string;
  name: string;
  slug: string;
  description: string;
  specifications: Record<string, string>;
  category: NamedRef;
  brand: NamedRef | null;
  status: ProductStatus;
  minPrice: number | null;
  currency: string;
  variants: Variant[];
  images: { url: string; altText: string | null }[];
}

export interface ProductInput {
  name: string;
  description: string;
  categoryId: string;
  brandId: string | null;
  specifications: Record<string, string>;
  variants: { sku: string; name: string; attributes: Record<string, string>; price: number; active: boolean }[];
  images: { url: string; altText: string }[];
}

export interface Category {
  id: string;
  name: string;
  slug: string;
  description: string | null;
}

export type Brand = Category;

export interface CartLine {
  id: string;
  productId: string;
  sku: string;
  productName: string;
  unitPrice: number;
  quantity: number;
  lineTotal: number;
  imageUrl: string | null;
}

export interface Cart {
  items: CartLine[];
  itemCount: number;
  subtotal: number;
  shippingFee: number;
  total: number;
  currency: string;
}

export interface Inventory {
  sku: string;
  quantityOnHand: number;
  quantityReserved: number;
  available: number;
  updatedAt: string;
}

export const ORDER_STATUSES = [
  'CREATED', 'PENDING_PAYMENT', 'CONFIRMED', 'PROCESSING', 'SHIPPED', 'DELIVERED', 'CANCELLED',
] as const;
export type OrderStatus = (typeof ORDER_STATUSES)[number];

export const PAYMENT_SIMULATIONS = ['SUCCESS', 'FAILURE', 'TIMEOUT', 'PENDING', 'DUPLICATE_CALLBACK'] as const;
export type PaymentSimulation = (typeof PAYMENT_SIMULATIONS)[number];

export interface ShippingAddress {
  recipient: string;
  line1: string;
  line2: string | null;
  city: string;
  state: string | null;
  postalCode: string;
  country: string;
  phone: string | null;
}

export interface Order {
  id: string;
  orderNumber: string;
  userId: string;
  status: OrderStatus;
  subtotal: number;
  shippingFee: number;
  total: number;
  currency: string;
  shippingAddress: ShippingAddress;
  paymentId: string | null;
  cancellationReason: string | null;
  items: { sku: string; productName: string; unitPrice: number; quantity: number; lineTotal: number }[];
  history: { fromStatus: OrderStatus | null; toStatus: OrderStatus; reason: string | null; at: string }[];
  createdAt: string;
}

export interface OrderStats {
  ordersByStatus: Record<OrderStatus, number>;
  revenue: number;
  currency: string;
  lowStockSkus: number;
}

export type PaymentStatus =
  | 'INITIATED' | 'PENDING' | 'AUTHORIZED' | 'CAPTURED' | 'FAILED' | 'VOIDED'
  | 'PARTIALLY_REFUNDED' | 'REFUNDED';

export interface Payment {
  id: string;
  orderId: string;
  userId: string;
  amount: number;
  currency: string;
  status: PaymentStatus;
  simulation: string;
  failureReason: string | null;
  refundedAmount: number;
  createdAt: string;
}

export interface Refund {
  id: string;
  amount: number;
  status: 'PENDING' | 'COMPLETED' | 'FAILED';
  reason: string | null;
  failureReason: string | null;
  createdAt: string;
}
