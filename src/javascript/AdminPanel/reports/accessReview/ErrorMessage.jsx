import React from 'react';
import PropTypes from 'prop-types';
import {useTranslation} from 'react-i18next';
import styles from './AccessReview.module.scss';

/** What the user can do, then the text of the server, which is always in English. */
const ErrorMessage = ({error}) => {
    const {t} = useTranslation('contentReportReact');
    return (
        <div className={styles.error} role="alert">
            {t('accessReview.error')} <span lang="en">({error.message})</span>
        </div>
    );
};

ErrorMessage.propTypes = {
    error: PropTypes.instanceOf(Error).isRequired
};

export default ErrorMessage;
