import React from 'react';
import {useTranslation} from 'react-i18next';
import styles from './AccessReview.module.scss';

const WORDS = ['workspace', 'token', 'scope', 'csv', 'basic', 'cas', 'spnego'];

const Glossary = () => {
    const {t} = useTranslation('contentReportReact');
    return (
        <details className={styles.details}>
            <summary>{t('accessReview.glossary.title')}</summary>
            <dl>
                {WORDS.map(word => (
                    <React.Fragment key={word}>
                        <dt>{t(`accessReview.glossary.${word}.word`)}</dt>
                        <dd>{t(`accessReview.glossary.${word}.meaning`)}</dd>
                    </React.Fragment>
                ))}
            </dl>
        </details>
    );
};

export default Glossary;
