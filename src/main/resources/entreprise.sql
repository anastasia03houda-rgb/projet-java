CREATE TABLE IF NOT EXISTS internova_entreprise_champs (
 entreprise_id BIGINT NOT NULL,
 cle VARCHAR(140) NOT NULL,
 valeur MEDIUMTEXT NOT NULL,
 PRIMARY KEY(entreprise_id,cle),
 FOREIGN KEY(entreprise_id) REFERENCES entreprises(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS internova_rdv (candidature_id BIGINT PRIMARY KEY, debut DATETIME NOT NULL, lieu VARCHAR(255) NOT NULL, CONSTRAINT fk_internova_rdv FOREIGN KEY (candidature_id) REFERENCES candidatures(id) ON DELETE CASCADE) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE IF NOT EXISTS internova_pieces_entreprise (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 affectation_id BIGINT NOT NULL,
 entreprise_id BIGINT NOT NULL,
 nature VARCHAR(50) NOT NULL,
 empreinte BINARY(32) NOT NULL,
 contenu MEDIUMBLOB NOT NULL,
 depot TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
 UNIQUE KEY unique_piece(affectation_id,entreprise_id,nature,empreinte),
 FOREIGN KEY(affectation_id) REFERENCES affectations(id),
 FOREIGN KEY(entreprise_id) REFERENCES entreprises(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
