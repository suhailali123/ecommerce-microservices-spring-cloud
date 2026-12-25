CREATE TABLE stock_reservation
(
    reference      varchar(255) PRIMARY KEY,
    items_payload  text         NOT NULL,
    result_payload text         NOT NULL
);

CREATE TABLE stock_release
(
    reference varchar(255) PRIMARY KEY
);
