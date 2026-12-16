-- Same tables as the original isp.sql (CREATE IF NOT EXISTS, so an existing isp database is untouched)
-- plus the NEW `payment` table used by the Billing & Payments feature.
CREATE TABLE IF NOT EXISTS `admin` (
  `id` int(25) NOT NULL,
  `username` varchar(255) NOT NULL,
  `password` varchar(255) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

CREATE TABLE IF NOT EXISTS `complain` (
  `ID` int(25) NOT NULL,
  `Complaint` varchar(255) NOT NULL,
  `Date` varchar(30) DEFAULT NULL,
  `Action` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

CREATE TABLE IF NOT EXISTS `customer` (
  `ID` int(25) NOT NULL,
  `Name` varchar(255) NOT NULL,
  `Contact` varchar(255) NOT NULL,
  `Address` varchar(255) NOT NULL,
  `Plan` varchar(255) DEFAULT NULL,
  `Sex` varchar(255) NOT NULL,
  `Purpose` varchar(255) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

CREATE TABLE IF NOT EXISTS `employee` (
  `ID` int(25) NOT NULL,
  `Name` varchar(255) NOT NULL,
  `Contact` varchar(255) NOT NULL,
  `JoinDate` varchar(255) NOT NULL,
  `Address` varchar(255) NOT NULL,
  `LeaveDate` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

CREATE TABLE IF NOT EXISTS `plan` (
  `ID` int(25) NOT NULL,
  `PlanName` varchar(255) NOT NULL,
  `Cost` int(25) NOT NULL,
  `Speed` varchar(25) NOT NULL,
  `Duration` varchar(255) NOT NULL,
  PRIMARY KEY (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

-- NEW FEATURE: Billing & Payments
CREATE TABLE IF NOT EXISTS `payment` (
  `ID` int NOT NULL AUTO_INCREMENT,
  `CustomerID` int(25) NOT NULL,
  `Amount` int NOT NULL,
  `Method` varchar(20) NOT NULL,
  `PaidOn` date NOT NULL,
  PRIMARY KEY (`ID`),
  KEY `idx_payment_customer` (`CustomerID`),
  CONSTRAINT `fk_payment_customer` FOREIGN KEY (`CustomerID`) REFERENCES `customer` (`ID`)
) ENGINE=InnoDB DEFAULT CHARSET=latin1;

INSERT IGNORE INTO `admin` (`id`, `username`, `password`) VALUES (1, 'admin', 'admin');
