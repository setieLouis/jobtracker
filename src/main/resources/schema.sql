CREATE TABLE offers (
    external_id VARCHAR(128) PRIMARY KEY,
    title VARCHAR(255) NOT NULL,
    city VARCHAR(128) NOT NULL,
    published_on DATE NOT NULL,
    first_seen TIMESTAMP WITH TIME ZONE NOT NULL
);
