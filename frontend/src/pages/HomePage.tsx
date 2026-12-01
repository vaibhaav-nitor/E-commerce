import { Link } from 'react-router-dom';
import { catalogApi } from '../api/endpoints';
import { ErrorAlert, Loading } from '../components/Feedback';
import { ProductCard } from '../components/ProductCard';
import { useAsync } from '../hooks/useAsync';

export function HomePage() {
  const categories = useAsync(() => catalogApi.categories(), 'categories');
  const newest = useAsync(() => catalogApi.products({ size: 8, sort: 'createdAt,desc' }), 'newest');

  return (
    <>
      <section className="hero p-4 p-md-5 mb-4">
        <h1 className="display-6 fw-bold">Shop the test catalogue</h1>
        <p className="mb-3">A realistic storefront for exercising microservices, from search to payment.</p>
        <Link className="btn btn-light" to="/products">Browse products</Link>
      </section>

      <section className="mb-4">
        <h2 className="h5">Categories</h2>
        <ErrorAlert error={categories.error} onRetry={categories.reload} />
        <div className="d-flex flex-wrap gap-2">
          {categories.data?.map((category) => (
            <Link key={category.id} className="btn btn-outline-secondary btn-sm"
              to={`/products?category=${category.slug}`}>
              {category.name}
            </Link>
          ))}
        </div>
      </section>

      <section>
        <h2 className="h5">Newest products</h2>
        <ErrorAlert error={newest.error} onRetry={newest.reload} />
        {newest.loading && <Loading />}
        <div className="row row-cols-1 row-cols-sm-2 row-cols-lg-4 g-3">
          {newest.data?.items.map((product) => (
            <div className="col" key={product.id}><ProductCard product={product} /></div>
          ))}
        </div>
      </section>
    </>
  );
}
