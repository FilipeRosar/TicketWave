ALTER TABLE organizations ADD COLUMN stripe_account_id VARCHAR(255) UNIQUE;
ALTER TABLE orders
    ADD COLUMN checkout_request_id UUID,
    ADD COLUMN stripe_session_id VARCHAR(255) UNIQUE,
    ADD COLUMN stripe_destination VARCHAR(255),
    ADD CONSTRAINT uk_orders_checkout_request UNIQUE (buyer_id, checkout_request_id);
